package eu.amadeos.commons.app;

import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.Module;
import eu.amadeos.commons.config.XdgDirectories;
import eu.amadeos.commons.desktop.Notifications;
import eu.amadeos.commons.i18n.LocaleSettings;
import eu.amadeos.commons.i18n.LocaleStore;
import eu.amadeos.commons.i18n.Messages;
import eu.amadeos.commons.i18n.RegionalFormats;
import eu.amadeos.commons.net.Network;
import eu.amadeos.commons.swing.AmadeUI;
import eu.amadeos.commons.theme.ThemeStore;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Starts an amadeOS application the same way everywhere: in the language of the desktop (or the
 * application's own language setting), with the desktop's network proxy ({@link Network}), on the EDT, with the desktop theme installed and followed, a
 * virtual-thread executor for background work and a Guice injector with the
 * {@link CommonsModule} plus the application's own modules.
 *
 * <pre>
 * public static void main(String[] args) {
 *     AmadeApplication.launch(new AppInfo("amade-mail", "Mailer", "mail"),
 *             injector -> injector.getInstance(MainPresenter.class).start(List.of(args)),
 *             new MailModule());
 * }
 * </pre>
 */
public final class AmadeApplication {
    private AmadeApplication() {
    }

    // --8<-- [start:launch]
    public static void launch(AppInfo app, Consumer<Injector> start, Module... modules) {
        // Before any Swing class is used, so that the JDK's own texts (OK, Cancel, file chooser) and every
        // date and number format follow the language as well.
        XdgDirectories xdg = XdgDirectories.system();
        LocaleSettings locales = new LocaleSettings(new LocaleStore(xdg.amadeosConfig()),
                xdg.appConfig(app.configName()), System.getenv());
        Locale locale = locales.locale();
        Locale.setDefault(locale);
        // Dates, times and numbers in the region of Settings > Date and Time, if one is chosen there.
        RegionalFormats.system().region().ifPresent(region -> Locale.setDefault(Locale.Category.FORMAT, region));
        // Before the first connection: the proxy of Settings > Network, followed while the program runs.
        Network.install();
        // Every notification names the program, so the desktop shows its name and applies its setting.
        Notifications.install(app);
        // Smooth text: Swing reads the setting once, before the first window, and amadeOS has no XSETTINGS daemon.
        AmadeUI.smoothText();
        LoggerFactory.getLogger(AmadeApplication.class).info("{} runs in {} (from {})", app.id(),
                locale.toLanguageTag(), locales.applied().source());
        SwingUtilities.invokeLater(() -> {
            JComponent.setDefaultLocale(locale);
            ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
            try {
                ThemeStore themes = ThemeStore.system();
                AmadeUI.install(themes.current());
                AmadeUI.follow(themes);
                List<Module> all = new ArrayList<>();
                all.add(new CommonsModule(app, executor, themes, xdg, locales));
                all.addAll(List.of(modules));
                start.accept(Guice.createInjector(all));
            } catch (RuntimeException e) {
                LoggerFactory.getLogger(AmadeApplication.class).error("{} failed to start", app.id(), e);
                JOptionPane.showMessageDialog(null, Messages.commons(locale).format("app.start-failed", app.title(), e),
                        app.title(), JOptionPane.ERROR_MESSAGE);
                executor.shutdownNow();
            }
        });
    }
    // --8<-- [end:launch]

    // --8<-- [start:launch-single]
    /**
     * Like {@link #launch}, but one window per user: started again without arguments, for example from the Front
     * Panel, the program does not open a second window. The new start hands over to the running one, which brings
     * its windows to the front ({@link SingleInstance#toFrontAll()}), and ends. A start with arguments, such as a
     * file to open, still runs on its own, as before.
     */
    public static void launchSingle(AppInfo app, String[] args, Consumer<Injector> start, Module... modules) {
        Optional<SingleInstance> instance = args.length == 0
                ? SingleInstance.claim(app, List.of())
                : Optional.of(SingleInstance.none());
        if (instance.isEmpty()) return;
        launch(app, injector -> {
            start.accept(injector);
            // A program that still runs without a window lets the next start open its own.
            instance.get().listen(request -> SingleInstance.toFrontAll(), SingleInstance::hasWindow);
        }, modules);
    }
    // --8<-- [end:launch-single]
}
