package eu.amadeos.commons.app;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.awt.Frame;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Keeps an application to one per user and display. The first start becomes the running instance; a later
 * start hands its arguments and working folder over and ends, and the running instance brings its window to
 * the front (or opens the file it was given) instead of a second window coming up.
 *
 * <pre>
 * public static void main(String[] args) {
 *     Optional&lt;SingleInstance&gt; instance = SingleInstance.claim(APP, List.of(args));
 *     if (instance.isEmpty()) return;               // the running one took over
 *     AmadeApplication.launch(APP, injector -&gt; {
 *         MainWindow window = injector.getInstance(MainWindow.class);
 *         window.setVisible(true);
 *         instance.get().listen(request -&gt; SingleInstance.toFront(window));
 *     }, new MyModule());
 * }
 * </pre>
 *
 * <p>The running instance listens on a Unix socket in {@code $XDG_RUNTIME_DIR} and holds a lock on a file next
 * to it, so that two starts at the same moment cannot both become the running one, and a socket left behind by
 * a program that crashed is replaced. If anything goes wrong, the program starts as usual: a second window is
 * better than none.
 */
public final class SingleInstance implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(SingleInstance.class);
    private static final String PROTOCOL = "amadeos-instance/1";
    private static final Duration WAIT = Duration.ofSeconds(3);
    /** Requests longer than this are not believed; a few paths are far less. */
    private static final int MAX_ARGUMENTS = 1000;

    /**
     * What a later start asked for.
     *
     * @param directory the folder it was started in, to resolve relative paths among the arguments
     * @param arguments its command line arguments
     */
    public record Request(Path directory, List<String> arguments) {
        public Request {
            arguments = List.copyOf(arguments);
        }

        /** An argument as a path, relative ones resolved against the folder the later start ran in. */
        public Path path(String argument) {
            return directory.resolve(argument);
        }
    }

    private final Path socket;
    private final FileChannel lockFile;
    private final FileLock lock;
    private final ServerSocketChannel server;
    private final List<Request> early = new ArrayList<>();
    private Consumer<Request> handler;
    private BooleanSupplier canTakeOver = () -> true;

    private enum Answer { TAKEN, REFUSED, NONE }
    private volatile boolean onEdt = true;

    private SingleInstance(Path socket, FileChannel lockFile, FileLock lock, ServerSocketChannel server) {
        this.socket = socket;
        this.lockFile = lockFile;
        this.lock = lock;
        this.server = server;
        if (server != null) {
            Thread.ofPlatform().daemon().name("single-instance").start(this::accept);
        }
    }

    // --8<-- [start:claim]
    /**
     * Becomes the running instance of the application, or hands the arguments to the one that runs.
     *
     * @return the running instance, empty if another one runs and took the arguments over: then end the program
     */
    public static Optional<SingleInstance> claim(AppInfo app, List<String> arguments) {
        return claim(socketPath(app.id(), System.getenv()), arguments, WAIT);
    }
    // --8<-- [end:claim]

    /** The same with a socket of one's own, for the tests. */
    static Optional<SingleInstance> claim(Path socket, List<String> arguments, Duration wait) {
        Request request = new Request(Path.of("").toAbsolutePath(), arguments);
        long deadline = System.nanoTime() + wait.toNanos();
        while (true) {
            Answer answer = send(socket, request);
            if (answer == Answer.TAKEN) {
                LOG.info("Handed {} over to the running instance", arguments);
                return Optional.empty();
            }
            if (answer == Answer.REFUSED) {
                // It runs without a window it could show (in the background); this start opens one.
                LOG.info("The running instance has no window to show; starting another");
                return Optional.of(none());
            }
            Optional<SingleInstance> own = tryToBecome(socket);
            if (own.isPresent()) return own;
            // Another start holds the lock but does not listen yet: it is starting right now.
            if (System.nanoTime() > deadline) {
                LOG.warn("The running instance at {} does not answer; starting another", socket);
                return Optional.of(none());
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.of(none());
            }
        }
    }

    /**
     * {@code $XDG_RUNTIME_DIR/<id>-<display>.socket}, or a file of the user's in the temporary folder. One per
     * display, so that a second login on another display has its own.
     */
    static Path socketPath(String id, Map<String, String> env) {
        String display = env.getOrDefault("DISPLAY", "").replaceAll("[^A-Za-z0-9.]", "_");
        String name = id + (display.isEmpty() ? "" : "-" + display) + ".socket";
        String runtime = env.get("XDG_RUNTIME_DIR");
        // A Unix socket path may have at most 107 bytes.
        if (runtime != null && !runtime.isBlank() && Files.isDirectory(Path.of(runtime))
                && runtime.length() + name.length() < 100) {
            return Path.of(runtime, name);
        }
        return Path.of(System.getProperty("java.io.tmpdir"), System.getProperty("user.name") + "-" + name);
    }

    // --8<-- [start:listen]
    /**
     * Every request of a later start goes to {@code handler}, on the Swing event thread; those that came before
     * this call follow at once.
     */
    public void listen(Consumer<Request> handler) {
        listen(handler, () -> true);
    }

    /**
     * The same, but a later start runs on its own while {@code canTakeOver} (asked on the Swing event thread) is
     * false, for example once the program's windows are closed and it only finishes something in the background.
     */
    public void listen(Consumer<Request> handler, BooleanSupplier canTakeOver) {
        List<Request> waiting;
        synchronized (this) {
            this.canTakeOver = canTakeOver;
            this.handler = handler;
            waiting = List.copyOf(early);
            early.clear();
        }
        waiting.forEach(this::deliver);
    }
    // --8<-- [end:listen]

    /** For the tests: hand requests over on the listening thread. */
    SingleInstance offEdt() {
        onEdt = false;
        return this;
    }

    // --8<-- [start:to-front]
    /** Shows the frame on top and active, also when it was minimized or on another workspace. */
    public static void toFront(Frame frame) {
        if (!frame.isVisible()) frame.setVisible(true);
        if ((frame.getExtendedState() & Frame.ICONIFIED) != 0) {
            frame.setExtendedState(frame.getExtendedState() & ~Frame.ICONIFIED);
        }
        // Java raises the window; the amadeOS window manager then makes it active and shows its workspace.
        frame.toFront();
    }
    // --8<-- [end:to-front]

    /**
     * Shows all windows of the program that are open or minimized, the first one, usually the main window, on
     * top. For programs with more than one window, such as a viewer with a window per file.
     */
    public static void toFrontAll() {
        List<Frame> frames = shownFrames();
        for (int i = frames.size() - 1; i >= 0; i--) toFront(frames.get(i));
    }

    /** Whether the program has a window open or minimized, which {@link #toFrontAll()} can show. */
    public static boolean hasWindow() {
        return !shownFrames().isEmpty();
    }

    private static List<Frame> shownFrames() {
        List<Frame> shown = new ArrayList<>();
        for (Frame frame : Frame.getFrames()) {
            boolean minimized = (frame.getExtendedState() & Frame.ICONIFIED) != 0;
            if (frame.isDisplayable() && (frame.isVisible() || minimized)) shown.add(frame);
        }
        return shown;
    }

    /** An instance that does not listen, for a start that runs on its own. */
    public static SingleInstance none() {
        return new SingleInstance(null, null, null, null);
    }

    /** Whether this one listens; false when the running instance did not answer and this started anyway. */
    public boolean isListening() {
        return server != null && server.isOpen();
    }

    /**
     * Stops listening, so that the next start is a new running instance. A program that stays in the background
     * without a window (to hand over the clipboard, for example) calls it when the window closes.
     */
    @Override
    public void close() {
        try {
            if (server != null && server.isOpen()) {
                server.close();
                Files.deleteIfExists(socket);
            }
            if (lock != null && lock.isValid()) lock.release();
            if (lockFile != null) lockFile.close();
        } catch (IOException e) {
            LOG.debug("Closing {}", socket, e);
        }
    }

    private static Optional<SingleInstance> tryToBecome(Path socket) {
        Path lockPath = socket.resolveSibling(socket.getFileName() + ".lock");
        FileChannel channel = null;
        try {
            channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock lock;
            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException e) {
                lock = null; // this program holds it already (the tests)
            }
            if (lock == null) {
                channel.close();
                return Optional.empty();
            }
            // Whoever held the lock before has ended: its socket, if any, is left over.
            Files.deleteIfExists(socket);
            ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
            server.bind(UnixDomainSocketAddress.of(socket));
            return Optional.of(new SingleInstance(socket, channel, lock, server));
        } catch (IOException | RuntimeException e) {
            LOG.warn("Cannot listen at {}; later starts open their own window", socket, e);
            try {
                if (channel != null) channel.close();
            } catch (IOException ignored) {
                // closing anyway
            }
            return Optional.of(none());
        }
    }

    private static Answer send(Path socket, Request request) {
        if (!Files.exists(socket)) return Answer.NONE;
        try (SocketChannel channel = SocketChannel.open(UnixDomainSocketAddress.of(socket));
             DataOutputStream out = new DataOutputStream(Channels.newOutputStream(channel))) {
            out.writeUTF(PROTOCOL);
            out.writeUTF(request.directory().toString());
            out.writeInt(request.arguments().size());
            for (String argument : request.arguments()) out.writeUTF(argument);
            out.flush();
            // The running instance answers once it has the request, so nothing is lost if it just ended.
            return switch (Channels.newInputStream(channel).read()) {
                case 1 -> Answer.TAKEN;
                case 0 -> Answer.REFUSED;
                default -> Answer.NONE;
            };
        } catch (IOException e) {
            return Answer.NONE;
        }
    }

    private void accept() {
        while (server.isOpen()) {
            try (SocketChannel client = server.accept()) {
                DataInputStream in = new DataInputStream(Channels.newInputStream(client));
                if (!PROTOCOL.equals(in.readUTF())) continue;
                Path directory = Path.of(in.readUTF());
                int count = in.readInt();
                if (count < 0 || count > MAX_ARGUMENTS) continue;
                List<String> arguments = new ArrayList<>(count);
                for (int i = 0; i < count; i++) arguments.add(in.readUTF());
                Request request = new Request(directory, arguments);
                boolean taken = takesOver();
                Channels.newOutputStream(client).write(taken ? 1 : 0);
                if (taken) received(request);
            } catch (IOException | RuntimeException e) {
                if (server.isOpen()) LOG.debug("A later start could not hand its request over", e);
            }
        }
    }

    private boolean takesOver() {
        BooleanSupplier check;
        synchronized (this) {
            // Still starting: its window comes.
            if (handler == null) return true;
            check = canTakeOver;
        }
        if (!onEdt) return check.getAsBoolean();
        boolean[] result = {true};
        try {
            SwingUtilities.invokeAndWait(() -> result[0] = check.getAsBoolean());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException e) {
            LOG.debug("Asking whether to take over", e);
        }
        return result[0];
    }

    private void received(Request request) {
        synchronized (this) {
            if (handler == null) {
                early.add(request);
                return;
            }
        }
        deliver(request);
    }

    private void deliver(Request request) {
        LOG.info("A later start asks for {}", request.arguments());
        if (onEdt) {
            SwingUtilities.invokeLater(() -> handler.accept(request));
        } else {
            handler.accept(request);
        }
    }
}
