package eu.amadeos.commons.swing;

import eu.amadeos.commons.theme.DesktopTheme;
import eu.amadeos.commons.theme.ThemeStore;

import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.UIResource;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicToggleButtonUI;
import java.awt.*;
import java.util.function.BiConsumer;

/**
 * The amadeOS Motif look for Swing: 3D bevels, Motif buttons, check boxes and radio buttons, and the
 * colours of the current {@link DesktopTheme} for every standard component. With a theme of the Horizon desktop
 * look, {@link HorizonUI} makes it flat.
 *
 * <p>Typical use (done by {@link eu.amadeos.commons.app.AmadeApplication}):
 * <pre>
 * ThemeStore themes = ThemeStore.system();
 * AmadeUI.install(themes.current());
 * AmadeUI.follow(themes);              // switch together with the desktop
 * </pre>
 *
 * <p>The theme's font size (Settings &gt; Font) scales the standard fonts; components with a font size of their
 * own follow with {@link #scaled(float)}.
 *
 * <p>Components that need colours beyond the standard ones register them with
 * {@link #style(JComponent, BiConsumer)}, so that they are repainted correctly after a theme change.
 * Never pass theme colours to {@code setBackground} directly: such colours would stay when the theme
 * changes.
 */
public final class AmadeUI {
    private static final String STYLER = "amade.styler";
    /** Factor of each font size 1 to 7 on the look and feel's fonts, close to CDE's font groups. */
    private static final float[] FONT_SCALES = {0.75f, 0.84f, 0.92f, 1.0f, 1.17f, 1.34f, 1.5f};
    private static volatile DesktopTheme theme = DesktopTheme.WARM_MOTIF;

    private AmadeUI() {
    }

    /** The theme the look was last installed with. */
    public static DesktopTheme theme() {
        return theme;
    }

    /**
     * Asks Swing for smooth (antialiased) text unless the user chose otherwise. Swing takes its text hints
     * from an XSETTINGS daemon, and amadeOS runs none, so without the property every label, menu and table
     * draws pixelated text. The launchers pass the same property in /etc/amadeos/java/app.options; this
     * covers a program started another way (from an IDE, a handbook example, a plain {@code java -jar}).
     * Swing reads the property once, the first time it asks for the desktop font hints, so it has to be set
     * before the look and feel is created.
     */
    public static void smoothText() {
        if (System.getProperty(AA_TEXT_PROPERTY) == null) {
            System.setProperty(AA_TEXT_PROPERTY, "on");
        }
    }

    /** The JDK's system property for the text antialiasing of Swing. */
    static final String AA_TEXT_PROPERTY = "awt.useSystemAAFontSettings";

    /** Installs the look with the given theme; call on the EDT before creating components. */
    public static void install(DesktopTheme newTheme) {
        DesktopTheme t = newTheme == null ? DesktopTheme.WARM_MOTIF : newTheme;
        theme = t;
        smoothText();
        try {
            if (!(UIManager.getLookAndFeel() instanceof javax.swing.plaf.metal.MetalLookAndFeel)) {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            }
        } catch (ReflectiveOperationException | UnsupportedLookAndFeelException e) {
            org.slf4j.LoggerFactory.getLogger(AmadeUI.class).warn("Cannot install the cross-platform look and feel", e);
        }
        HorizonUI.reset();

        ColorUIResource base = res(t.base());
        ColorUIResource highlight = res(t.highlight());
        ColorUIResource softHighlight = res(t.softHighlight());
        ColorUIResource shadow = res(t.shadow());
        ColorUIResource darkShadow = res(t.darkShadow());
        ColorUIResource sunken = res(t.sunkenBg());
        ColorUIResource text = res(t.textActive());
        ColorUIResource inactive = res(t.textInactive());
        ColorUIResource field = res(t.fieldBackground());
        ColorUIResource fieldText = res(t.fieldText());
        ColorUIResource selection = res(t.selectionBackground());
        ColorUIResource selectionText = res(t.selectionText());

        put("control", base);
        put("controlHighlight", highlight);
        put("controlLtHighlight", highlight);
        put("controlShadow", shadow);
        put("controlDkShadow", darkShadow);
        put("controlText", text);
        put("textInactiveText", inactive);

        put("Panel.background", base);
        put("Panel.foreground", text);
        put("Viewport.background", base);
        put("Label.foreground", text);
        put("Label.disabledForeground", inactive);
        put("TitledBorder.titleColor", text);
        put("OptionPane.background", base);
        put("OptionPane.messageForeground", text);
        put("ToolTip.background", softHighlight);
        put("ToolTip.foreground", res(DesktopTheme.isDark(t.softHighlight()) ? Color.WHITE : Color.BLACK));

        put("ButtonUI", AmadeButtonUI.class.getName());
        put("Button.background", base);
        put("Button.foreground", text);
        put("Button.select", sunken);
        put("Button.focus", shadow);
        put("Button.border", new MotifButtonBorder(2));
        put("ToggleButtonUI", AmadeToggleButtonUI.class.getName());
        put("ToggleButton.background", base);
        put("ToggleButton.foreground", text);
        put("ToggleButton.select", sunken);
        put("ToggleButton.border", new MotifButtonBorder(2));
        // The text of a switched-off check box or radio button in the palette's inactive text colour; Swing's
        // basic look etches it in shades of the background, which vanish on black (high contrast).
        put("CheckBox.disabledText", inactive);
        put("RadioButton.disabledText", inactive);
        // The same for push and toggle buttons, and a switched-off combo box keeps the palette's background
        // instead of Metal's light grey, so that toolbars stay readable on dark palettes.
        put("Button.disabledText", inactive);
        put("ToggleButton.disabledText", inactive);
        put("ComboBox.disabledBackground", base);
        put("ComboBox.disabledForeground", inactive);

        // Flat Metal gradients: no Ocean blue, and two ratios + three colours as Metal's painter expects.
        java.util.List<?> flat = java.util.Arrays.asList(0.0f, 0.0f, base, base, base);
        for (String key : new String[]{"MenuBar", "MenuItem", "CheckBoxMenuItem", "RadioButtonMenuItem", "Button",
                "ToggleButton", "CheckBox", "RadioButton", "ScrollBar", "Slider"}) {
            put(key + ".gradient", flat);
        }

        put("MenuBarUI", "javax.swing.plaf.basic.BasicMenuBarUI");
        put("MenuBar.background", base);
        put("MenuBar.border", new MotifBevelBorder(true, 2));
        for (String key : new String[]{"Menu", "MenuItem", "CheckBoxMenuItem", "RadioButtonMenuItem"}) {
            put(key + "UI", "javax.swing.plaf.basic.Basic" + key + "UI");
            put(key + ".background", base);
            put(key + ".foreground", text);
            put(key + ".selectionBackground", softHighlight);
            put(key + ".selectionForeground", text);
            put(key + ".acceleratorForeground", inactive);
            put(key + ".acceleratorSelectionForeground", text);
            put(key + ".disabledForeground", inactive);
            put(key + ".border", BorderFactory.createEmptyBorder(2, 6, 2, 6));
        }
        put("CheckBoxMenuItem.checkIcon", new MotifMenuCheckIcon());
        put("RadioButtonMenuItem.checkIcon", new MotifRadioButtonIcon());
        put("PopupMenu.background", base);
        put("PopupMenu.border", new MotifBevelBorder(true, 2));
        put("Separator.background", shadow);
        put("Separator.foreground", highlight);
        put("PopupMenuSeparator.background", shadow);
        put("PopupMenuSeparator.foreground", highlight);

        put("CheckBoxUI", AmadeCheckBoxUI.class.getName());
        put("CheckBox.background", base);
        put("CheckBox.foreground", text);
        put("CheckBox.focus", shadow);
        put("CheckBox.icon", new MotifCheckBoxIcon());
        put("RadioButtonUI", AmadeRadioButtonUI.class.getName());
        put("RadioButton.background", base);
        put("RadioButton.foreground", text);
        put("RadioButton.focus", shadow);
        put("RadioButton.icon", new MotifRadioButtonIcon());

        for (String key : new String[]{"TextField", "FormattedTextField", "PasswordField", "TextArea", "EditorPane",
                "TextPane"}) {
            put(key + ".background", field);
            put(key + ".foreground", fieldText);
            put(key + ".caretForeground", fieldText);
            put(key + ".selectionBackground", selection);
            put(key + ".selectionForeground", selectionText);
            put(key + ".inactiveForeground", inactive);
        }
        put("TextField.border", new MotifBevelBorder(false, 2));
        put("FormattedTextField.border", new MotifBevelBorder(false, 2));
        put("PasswordField.border", new MotifBevelBorder(false, 2));
        put("TextField.inactiveBackground", base);

        for (String key : new String[]{"List", "Table", "Tree"}) {
            put(key + ".background", field);
            put(key + ".foreground", fieldText);
            put(key + ".selectionBackground", selection);
            put(key + ".selectionForeground", selectionText);
        }
        put("Table.gridColor", res(t.isDark() ? t.shadow() : t.softHighlight()));
        put("Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder(1, 1, 1, 1));
        put("TableHeader.background", base);
        put("TableHeader.foreground", text);
        put("Tree.textBackground", field);
        put("Tree.textForeground", fieldText);
        put("Tree.selectionBorderColor", selection);
        put("Tree.hash", shadow);

        put("ComboBox.background", base);
        put("ComboBox.foreground", text);
        put("ComboBox.selectionBackground", selection);
        put("ComboBox.selectionForeground", selectionText);
        put("Spinner.background", base);
        put("Spinner.foreground", text);

        put("ScrollBarUI", "javax.swing.plaf.basic.BasicScrollBarUI");
        put("ScrollPane.background", base);
        put("ScrollPane.border", new MotifBevelBorder(false, 2));
        put("ScrollBar.background", sunken);
        put("ScrollBar.thumb", base);
        put("ScrollBar.thumbHighlight", highlight);
        put("ScrollBar.thumbShadow", shadow);
        put("ScrollBar.thumbDarkShadow", darkShadow);
        put("ScrollBar.track", sunken);

        // Sliders and progress bars: Metal paints them in its own blue and grey, whatever the theme says
        put("SliderUI", AmadeSliderUI.class.getName());
        put("Slider.background", base);
        put("Slider.foreground", text);
        put("Slider.tickColor", text);
        put("Slider.focus", shadow);
        put("ProgressBarUI", "javax.swing.plaf.basic.BasicProgressBarUI");
        put("ProgressBar.background", sunken);
        ColorUIResource fill = res(fillColor(t));
        put("ProgressBar.foreground", fill);
        put("ProgressBar.selectionForeground", res(DesktopTheme.isDark(fill) ? Color.WHITE : Color.BLACK));
        put("ProgressBar.selectionBackground", text);
        put("ProgressBar.border", new MotifBevelBorder(false, 2));

        put("SplitPane.background", base);
        put("SplitPane.dividerSize", 8);
        put("TabbedPane.background", base);
        put("TabbedPane.foreground", text);
        put("TabbedPane.selected", softHighlight);
        put("TabbedPane.contentBorderInsets", new Insets(2, 2, 2, 2));

        // The Horizon desktop look: flat buttons, fields, check boxes, scroll bars, menus and tabs
        if (HorizonUI.active(t)) HorizonUI.install(t);

        installFonts(fontScale());
    }

    /**
     * The factor of the theme's font size on the look and feel's fonts: 1 at the default size 4. Components
     * that choose their own font size multiply it with this factor to follow the desktop's font size.
     */
    public static float fontScale() {
        return fontScale(theme.fontSize());
    }

    /** The factor of a font size, {@link DesktopTheme#MIN_FONT_SIZE} to {@link DesktopTheme#MAX_FONT_SIZE}, e.g. for a preview. */
    public static float fontScale(int fontSize) {
        return FONT_SCALES[Math.clamp(fontSize, DesktopTheme.MIN_FONT_SIZE, DesktopTheme.MAX_FONT_SIZE)
                - DesktopTheme.MIN_FONT_SIZE];
    }

    // --8<-- [start:fonts]
    /** A font size of the application's own, scaled by {@link #fontScale()}. */
    public static float scaled(float size) {
        return Math.round(size * fontScale() * 2) / 2f;
    }

    // Starts from the look and feel's own fonts every time, so that sizes never compound.
    private static void installFonts(float scale) {
        UIDefaults defaults = UIManager.getLookAndFeelDefaults();
        // Horizon writes everything in the regular weight; Metal makes most controls bold
        boolean plain = HorizonUI.active(theme);
        for (Object key : java.util.List.copyOf(defaults.keySet())) {
            if (!(key instanceof String name) || !name.endsWith("font")) continue;
            if (defaults.get(key) instanceof Font font) {
                Font sized = font.deriveFont((float) Math.round(font.getSize2D() * scale));
                put(name, new FontUIResource(plain ? sized.deriveFont(Font.PLAIN) : sized));
            }
        }
    }
    // --8<-- [end:fonts]

    // --8<-- [start:apply]
    /**
     * Installs a new theme and updates every open window; call on the EDT. Components registered with
     * {@link #style(JComponent, BiConsumer)} get their extra colours again.
     */
    public static void apply(DesktopTheme newTheme) {
        install(newTheme);
        for (Window window : Window.getWindows()) {
            SwingUtilities.updateComponentTreeUI(window);
            restyle(window);
            window.repaint();
        }
    }
    // --8<-- [end:apply]

    // --8<-- [start:follow]
    /** Follows theme changes of the desktop: watches the theme files and applies changes on the EDT. */
    public static void follow(ThemeStore store) {
        store.addListener(changed -> SwingUtilities.invokeLater(() -> apply(changed)));
        store.watch();
    }
    // --8<-- [end:follow]

    // --8<-- [start:style]
    /**
     * Gives a component colours beyond the standard ones, e.g. a white message pane or a highlighted bar.
     * The styler runs now and after every theme change.
     */
    public static <C extends JComponent> C style(C component, BiConsumer<? super C, DesktopTheme> styler) {
        @SuppressWarnings("unchecked")
        BiConsumer<JComponent, DesktopTheme> stored = (BiConsumer<JComponent, DesktopTheme>) (BiConsumer<?, ?>) styler;
        component.putClientProperty(STYLER, stored);
        stored.accept(component, theme);
        return component;
    }
    // --8<-- [end:style]

    /** Runs the stylers of the component and all its children; public for tests and custom windows. */
    @SuppressWarnings("unchecked")
    public static void restyle(Component root) {
        if (root instanceof JComponent c && c.getClientProperty(STYLER) instanceof BiConsumer<?, ?> styler) {
            ((BiConsumer<JComponent, DesktopTheme>) styler).accept(c, theme);
        }
        if (root instanceof JMenu menu) restyle(menu.getPopupMenu());
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) restyle(child);
        }
    }

    // ---- helpers ---------------------------------------------------------------------------------

    /** A sunken bevel as around lists, text areas and scroll panes. */
    public static Border sunken() {
        return new MotifBevelBorder(false, 2);
    }

    /** A raised bevel as around panels and the menu bar. */
    public static Border raised() {
        return new MotifBevelBorder(true, 2);
    }

    /** A small filled circle, e.g. an account or category marker. */
    public static Icon colorDot(Color color, int size) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(color);
                g2.fillOval(x, y, size, size);
                g2.setColor(theme.darkShadow());
                g2.drawOval(x, y, size - 1, size - 1);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    /** Paints a Motif bevel in the colours of the current theme. */
    public static void paintBevel(Graphics g, int x, int y, int width, int height, boolean raised, int thickness) {
        DesktopTheme t = theme;
        if (HorizonUI.active(t)) {
            HorizonUI.paintFrame(g, x, y, width, height);
            return;
        }
        Color tl1 = raised ? t.highlight() : t.darkShadow();
        Color tl2 = raised ? t.softHighlight() : t.shadow();
        Color br1 = raised ? t.darkShadow() : t.highlight();
        Color br2 = raised ? t.shadow() : t.softHighlight();
        for (int i = 0; i < thickness; i++) {
            g.setColor(i == 0 ? tl1 : tl2);
            g.drawLine(x + i, y + i, x + width - 1 - i, y + i);
            g.drawLine(x + i, y + i, x + i, y + height - 1 - i);
            g.setColor(i == 0 ? br1 : br2);
            g.drawLine(x + i, y + height - 1 - i, x + width - 1 - i, y + height - 1 - i);
            g.drawLine(x + width - 1 - i, y + i, x + width - 1 - i, y + height - 1 - i);
        }
    }

    // --8<-- [start:fill]
    /**
     * The filled part of sliders and progress bars: the selection colour, or where that hardly stands out from the
     * sunken groove (themes whose active title bar is the base colour, e.g. Classic Gray) a shadow tone.
     */
    public static Color fillColor(DesktopTheme t) {
        Color fill = t.selectionBackground();
        if (distance(fill, t.sunkenBg()) >= 150) return fill;
        return DesktopTheme.isDark(t.sunkenBg()) ? t.highlight() : t.darkShadow();
    }
    // --8<-- [end:fill]

    private static int distance(Color a, Color b) {
        return Math.abs(a.getRed() - b.getRed()) + Math.abs(a.getGreen() - b.getGreen())
                + Math.abs(a.getBlue() - b.getBlue());
    }

    private static ColorUIResource res(Color color) {
        return new ColorUIResource(color);
    }

    private static void put(String key, Object value) {
        UIManager.put(key, value);
    }

    /** Sets a colour only if the application did not choose its own. */
    private static void defaultColors(AbstractButton b) {
        if (b.getBackground() == null || b.getBackground() instanceof UIResource) b.setBackground(res(theme.base()));
        if (b.getForeground() == null || b.getForeground() instanceof UIResource) b.setForeground(res(theme.textActive()));
    }

    // ---- borders ---------------------------------------------------------------------------------

    /** Motif 3D bevel border. */
    public static class MotifBevelBorder extends AbstractBorder implements UIResource {
        private final boolean raised;
        private final int thickness;

        public MotifBevelBorder(boolean raised, int thickness) {
            this.raised = raised;
            this.thickness = thickness;
        }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            paintBevel(g, x, y, width, height, raised, thickness);
        }

        @Override
        public Insets getBorderInsets(Component c) {
            if (c instanceof JScrollPane || c instanceof JMenuBar || c instanceof JPopupMenu) {
                return new Insets(thickness, thickness, thickness, thickness);
            }
            return new Insets(thickness + 3, thickness + 8, thickness + 3, thickness + 8);
        }

        @Override
        public Insets getBorderInsets(Component c, Insets insets) {
            Insets ins = getBorderInsets(c);
            insets.set(ins.top, ins.left, ins.bottom, ins.right);
            return insets;
        }
    }

    /** Button border that is sunken while the button is pressed or selected. */
    public static class MotifButtonBorder extends AbstractBorder implements UIResource {
        private final int thickness;

        public MotifButtonBorder(int thickness) {
            this.thickness = thickness;
        }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            if (HorizonUI.active()) return; // AmadeButtonUI paints the rounded face
            boolean sunken = false;
            if (c instanceof AbstractButton b) {
                ButtonModel model = b.getModel();
                sunken = (model.isArmed() && model.isPressed()) || model.isSelected();
            }
            paintBevel(g, x, y, width, height, !sunken, thickness);
        }

        @Override
        public Insets getBorderInsets(Component c) {
            Insets margin = c instanceof AbstractButton b ? b.getMargin() : null;
            if (margin != null) {
                return new Insets(thickness + margin.top, thickness + margin.left,
                        thickness + margin.bottom, thickness + margin.right);
            }
            return new Insets(thickness + 2, thickness + 6, thickness + 2, thickness + 6);
        }

        @Override
        public Insets getBorderInsets(Component c, Insets insets) {
            Insets ins = getBorderInsets(c);
            insets.set(ins.top, ins.left, ins.bottom, ins.right);
            return insets;
        }
    }

    // ---- button UIs ------------------------------------------------------------------------------

    /** Motif push button: bold label, lighter while hovered, sunken and shifted by one pixel while pressed. */
    public static class AmadeButtonUI extends BasicButtonUI {
        private static final AmadeButtonUI INSTANCE = new AmadeButtonUI();

        public static ComponentUI createUI(JComponent c) {
            return INSTANCE;
        }

        @Override
        public void installUI(JComponent c) {
            super.installUI(c);
            AbstractButton b = (AbstractButton) c;
            b.setOpaque(true);
            b.setFocusPainted(false);
            b.setRolloverEnabled(true);
            defaultColors(b);
            boolean flat = HorizonUI.active();
            if (b.getBorder() == null || b.getBorder() instanceof UIResource) {
                b.setBorder(flat ? new HorizonUI.FlatButtonBorder() : new MotifButtonBorder(2));
            }
            if (b.getFont() == null || b.getFont() instanceof UIResource) {
                b.setFont(new javax.swing.plaf.FontUIResource(b.getFont().deriveFont(flat ? Font.PLAIN : Font.BOLD,
                        12.0f)));
            }
        }

        @Override
        public void paint(Graphics g, JComponent c) {
            AbstractButton b = (AbstractButton) c;
            ButtonModel model = b.getModel();
            DesktopTheme t = theme;
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (HorizonUI.active(t)) {
                HorizonUI.paintButton(g2, b);
                super.paint(g2, c);
                return;
            }
            boolean pressed = model.isArmed() && model.isPressed();
            Color bg;
            if (pressed) bg = t.sunkenBg();
            else if (model.isRollover() && b.isEnabled()) bg = t.softHighlight();
            else bg = b.getBackground() != null ? b.getBackground() : t.base();
            g2.setColor(bg);
            g2.fillRect(0, 0, c.getWidth(), c.getHeight());
            if (pressed) g2.translate(1, 1);
            super.paint(g2, c);
            if (pressed) g2.translate(-1, -1);
        }

        @Override
        protected void paintText(Graphics g, AbstractButton b, java.awt.Rectangle textRect, String text) {
            if (b.getModel().isEnabled()) {
                super.paintText(g, b, textRect, text);
            } else {
                paintDisabledText(g, b, textRect, text, getPropertyPrefix());
            }
        }
    }

    /** Motif toggle button: sunken while selected. */
    /** Draws the text of a switched-off button in {@code <prefix>disabledText} instead of etching it. */
    private static void paintDisabledText(Graphics g, AbstractButton b, java.awt.Rectangle textRect, String text,
                                          String prefix) {
        java.awt.Color color = javax.swing.UIManager.getColor(prefix + "disabledText");
        g.setColor(color != null ? color : b.getForeground());
        java.awt.FontMetrics fm = b.getFontMetrics(b.getFont());
        javax.swing.plaf.basic.BasicGraphicsUtils.drawStringUnderlineCharAt(b, (Graphics2D) g, text,
                b.getDisplayedMnemonicIndex(), textRect.x, textRect.y + fm.getAscent());
    }

    // --8<-- [start:check-box-ui]
    /** Check boxes with a readable text when switched off, on every palette. */
    public static class AmadeCheckBoxUI extends javax.swing.plaf.basic.BasicCheckBoxUI {
        private static final AmadeCheckBoxUI INSTANCE = new AmadeCheckBoxUI();

        public static ComponentUI createUI(JComponent c) {
            return INSTANCE;
        }

        @Override
        protected void paintText(Graphics g, AbstractButton b, java.awt.Rectangle textRect, String text) {
            if (b.getModel().isEnabled()) {
                super.paintText(g, b, textRect, text);
            } else {
                paintDisabledText(g, b, textRect, text, getPropertyPrefix());
            }
        }
    }
    // --8<-- [end:check-box-ui]

    /** Radio buttons with a readable text when switched off, on every palette. */
    public static class AmadeRadioButtonUI extends javax.swing.plaf.basic.BasicRadioButtonUI {
        private static final AmadeRadioButtonUI INSTANCE = new AmadeRadioButtonUI();

        public static ComponentUI createUI(JComponent c) {
            return INSTANCE;
        }

        @Override
        protected void paintText(Graphics g, AbstractButton b, java.awt.Rectangle textRect, String text) {
            if (b.getModel().isEnabled()) {
                super.paintText(g, b, textRect, text);
            } else {
                paintDisabledText(g, b, textRect, text, getPropertyPrefix());
            }
        }
    }

    public static class AmadeToggleButtonUI extends BasicToggleButtonUI {
        private static final AmadeToggleButtonUI INSTANCE = new AmadeToggleButtonUI();

        public static ComponentUI createUI(JComponent c) {
            return INSTANCE;
        }

        @Override
        public void installUI(JComponent c) {
            super.installUI(c);
            AbstractButton b = (AbstractButton) c;
            b.setOpaque(true);
            b.setFocusPainted(false);
            b.setRolloverEnabled(true);
            defaultColors(b);
            if (b.getBorder() == null || b.getBorder() instanceof UIResource) {
                b.setBorder(HorizonUI.active() ? new HorizonUI.FlatButtonBorder() : new MotifButtonBorder(2));
            }
        }

        @Override
        public void paint(Graphics g, JComponent c) {
            AbstractButton b = (AbstractButton) c;
            ButtonModel model = b.getModel();
            DesktopTheme t = theme;
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (HorizonUI.active(t)) {
                HorizonUI.paintButton(g2, b);
                super.paint(g2, c);
                return;
            }
            boolean down = model.isSelected() || (model.isArmed() && model.isPressed());
            Color bg = down ? t.sunkenBg() : model.isRollover() && b.isEnabled() ? t.softHighlight() : t.base();
            g2.setColor(bg);
            g2.fillRect(0, 0, c.getWidth(), c.getHeight());
            if (down) g2.translate(1, 1);
            super.paint(g2, c);
            if (down) g2.translate(-1, -1);
        }

        @Override
        protected void paintText(Graphics g, AbstractButton b, java.awt.Rectangle textRect, String text) {
            if (b.getModel().isEnabled()) {
                super.paintText(g, b, textRect, text);
            } else {
                paintDisabledText(g, b, textRect, text, getPropertyPrefix());
            }
        }
    }

    // ---- sliders ---------------------------------------------------------------------------------

    /**
     * The slider as in CDE: a sunken groove, filled from the minimum up to the value in the selection colour, and
     * a raised thumb with a notch, all in the colours of the current theme.
     */
    public static class AmadeSliderUI extends javax.swing.plaf.basic.BasicSliderUI {
        private static final int GROOVE = 8;

        public static ComponentUI createUI(JComponent c) {
            return new AmadeSliderUI((JSlider) c);
        }

        public AmadeSliderUI(JSlider slider) {
            super(slider);
        }

        @Override
        protected Dimension getThumbSize() {
            return slider.getOrientation() == JSlider.HORIZONTAL ? new Dimension(12, 18) : new Dimension(18, 12);
        }

        @Override
        public void paintTrack(Graphics g) {
            DesktopTheme t = theme;
            Rectangle r = trackRect;
            boolean horizontal = slider.getOrientation() == JSlider.HORIZONTAL;
            int x = horizontal ? r.x : r.x + (r.width - GROOVE) / 2;
            int y = horizontal ? r.y + (r.height - GROOVE) / 2 : r.y;
            int w = horizontal ? r.width : GROOVE;
            int h = horizontal ? GROOVE : r.height;
            g.setColor(t.sunkenBg());
            g.fillRect(x, y, w, h);
            // The part from the minimum to the thumb; the minimum is left (right to left: right) or at the bottom,
            // and on the other side when the slider is inverted.
            g.setColor(slider.isEnabled() ? fillColor(t) : t.shadow());
            if (horizontal) {
                int mid = thumbRect.x + thumbRect.width / 2;
                boolean fromLeft = slider.getComponentOrientation().isLeftToRight() != slider.getInverted();
                int from = fromLeft ? x + 2 : mid;
                int to = fromLeft ? mid : x + w - 2;
                g.fillRect(from, y + 2, Math.max(0, to - from), h - 4);
            } else {
                int mid = thumbRect.y + thumbRect.height / 2;
                boolean fromBottom = !slider.getInverted();
                int from = fromBottom ? mid : y + 2;
                int to = fromBottom ? y + h - 2 : mid;
                g.fillRect(x + 2, from, w - 4, Math.max(0, to - from));
            }
            paintBevel(g, x, y, w, h, false, 2);
        }

        @Override
        public void paintThumb(Graphics g) {
            DesktopTheme t = theme;
            Rectangle r = thumbRect;
            g.setColor(t.base());
            g.fillRect(r.x, r.y, r.width, r.height);
            paintBevel(g, r.x, r.y, r.width, r.height, true, 2);
            if (slider.getOrientation() == JSlider.HORIZONTAL) {
                int cx = r.x + r.width / 2;
                g.setColor(t.shadow());
                g.drawLine(cx - 1, r.y + 4, cx - 1, r.y + r.height - 5);
                g.setColor(t.highlight());
                g.drawLine(cx, r.y + 4, cx, r.y + r.height - 5);
            } else {
                int cy = r.y + r.height / 2;
                g.setColor(t.shadow());
                g.drawLine(r.x + 4, cy - 1, r.x + r.width - 5, cy - 1);
                g.setColor(t.highlight());
                g.drawLine(r.x + 4, cy, r.x + r.width - 5, cy);
            }
        }
    }

    // ---- icons -----------------------------------------------------------------------------------

    /** Check mark of check box menu items; drawn only for selected items. */
    public static class MotifMenuCheckIcon implements Icon, UIResource {
        private static final int SIZE = 12;

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            paintBevel(g2, x, y, SIZE, SIZE, false, 1);
            g2.setColor(theme.sunkenBg());
            g2.fillRect(x + 1, y + 1, SIZE - 2, SIZE - 2);
            // BasicMenuItemUI paints the check icon for selected and unselected items alike.
            if (c instanceof AbstractButton b && b.isSelected()) {
                g2.setColor(theme.textActive());
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawLine(x + 2, y + 6, x + 5, y + 9);
                g2.drawLine(x + 5, y + 9, x + 9, y + 3);
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }

    /** Motif check box. */
    public static class MotifCheckBoxIcon implements Icon, UIResource {
        private static final int SIZE = 13;

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            paintBevel(g2, x, y, SIZE, SIZE, false, 1);
            g2.setColor(theme.sunkenBg());
            g2.fillRect(x + 1, y + 1, SIZE - 2, SIZE - 2);
            if (c instanceof AbstractButton b && b.isSelected()) {
                g2.setColor(theme.textActive());
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setStroke(new BasicStroke(1.8f));
                g2.drawLine(x + 2, y + 6, x + 5, y + 10);
                g2.drawLine(x + 5, y + 10, x + 10, y + 3);
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }

    /** Motif radio button (round, as in later CDE versions). */
    public static class MotifRadioButtonIcon implements Icon, UIResource {
        private static final int SIZE = 13;

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(theme.sunkenBg());
            g2.fillOval(x + 1, y + 1, SIZE - 2, SIZE - 2);
            g2.setColor(theme.darkShadow());
            g2.drawArc(x, y, SIZE - 1, SIZE - 1, 45, 180);
            g2.setColor(theme.highlight());
            g2.drawArc(x, y, SIZE - 1, SIZE - 1, 225, 180);
            if (c instanceof AbstractButton b && b.isSelected()) {
                g2.setColor(theme.textActive());
                g2.fillOval(x + SIZE / 2 - 2, y + SIZE / 2 - 2, 5, 5);
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }
}
