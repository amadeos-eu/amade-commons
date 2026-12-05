package eu.amadeos.commons.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SingleInstanceTest {
    private static final Duration WAIT = Duration.ofSeconds(2);

    @TempDir
    Path dir;

    // --8<-- [start:hand-over]
    @Test
    void theFirstStartRunsAndALaterOneHandsItsArgumentsOver() throws Exception {
        Path socket = dir.resolve("app.socket");
        LinkedBlockingQueue<SingleInstance.Request> received = new LinkedBlockingQueue<>();
        try (SingleInstance first = SingleInstance.claim(socket, List.of(), WAIT).orElseThrow().offEdt()) {
            assertTrue(first.isListening());
            first.listen(received::add);

            Optional<SingleInstance> second = SingleInstance.claim(socket, List.of("--file", "a b.png", ""), WAIT);

            assertTrue(second.isEmpty(), "the second start ends");
            SingleInstance.Request request = received.poll(5, TimeUnit.SECONDS);
            assertNotNull(request);
            assertEquals(List.of("--file", "a b.png", ""), request.arguments(), "spaces and empty arguments survive");
            assertEquals(Path.of("").toAbsolutePath(), request.directory());
            assertEquals(Path.of("").toAbsolutePath().resolve("a b.png"), request.path("a b.png"));
        }
    }
    // --8<-- [end:hand-over]

    @Test
    void requestsBeforeListeningAreKept() throws Exception {
        Path socket = dir.resolve("app.socket");
        LinkedBlockingQueue<SingleInstance.Request> received = new LinkedBlockingQueue<>();
        try (SingleInstance first = SingleInstance.claim(socket, List.of(), WAIT).orElseThrow().offEdt()) {
            assertTrue(SingleInstance.claim(socket, List.of("one"), WAIT).isEmpty());
            first.listen(received::add);
            assertEquals(List.of("one"), received.poll(5, TimeUnit.SECONDS).arguments());
        }
    }

    @Test
    void afterClosingTheNextStartRunsItself() {
        Path socket = dir.resolve("app.socket");
        SingleInstance.claim(socket, List.of(), WAIT).orElseThrow().close();
        assertFalse(Files.exists(socket), "the socket is removed");
        try (SingleInstance next = SingleInstance.claim(socket, List.of(), WAIT).orElseThrow()) {
            assertTrue(next.isListening());
        }
    }

    @Test
    void aSocketLeftBehindByACrashIsReplaced() throws Exception {
        Path socket = dir.resolve("app.socket");
        Files.createFile(socket);
        try (SingleInstance instance = SingleInstance.claim(socket, List.of(), WAIT).orElseThrow()) {
            assertTrue(instance.isListening());
        }
    }

    @Test
    void oneSocketPerDisplayInTheRuntimeFolder() {
        Path path = SingleInstance.socketPath("amade-screenshot",
                Map.of("XDG_RUNTIME_DIR", dir.toString(), "DISPLAY", ":0.0"));
        assertEquals(dir.resolve("amade-screenshot-_0.0.socket"), path);
        Path fallback = SingleInstance.socketPath("amade-screenshot", Map.of());
        assertTrue(fallback.getFileName().toString().endsWith("-amade-screenshot.socket"));
    }

    @Test
    void aStartThatRunsOnItsOwnDoesNotListen() {
        try (SingleInstance none = SingleInstance.none()) {
            assertFalse(none.isListening());
            none.listen(request -> {
                throw new AssertionError("nobody can reach it");
            });
        }
    }

    @Test
    void aProgramWithoutAWindowLetsTheNextStartRunItself() throws Exception {
        Path socket = dir.resolve("app.socket");
        LinkedBlockingQueue<SingleInstance.Request> received = new LinkedBlockingQueue<>();
        try (SingleInstance first = SingleInstance.claim(socket, List.of(), WAIT).orElseThrow().offEdt()) {
            first.listen(received::add, () -> false);
            Optional<SingleInstance> second = SingleInstance.claim(socket, List.of(), WAIT);
            assertTrue(second.isPresent(), "the second start opens its own window");
            assertFalse(second.get().isListening(), "the first one keeps the socket");
            assertTrue(received.isEmpty());
        }
    }
}
