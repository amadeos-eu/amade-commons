# 62. Settings

Every application of this book follows the desktop theme ([chapter 42](42-look.md#following-the-desktop-themestore)). This chapter is the other end: Settings, amadeOS's successor of CDE's Style Manager (dtstyle), where the user picks the theme, the text size, the backdrop, the workspace names and the Front Panel, keyboard, mouse, bell, the resolution and arrangement of the monitors, screen saver, window behaviour, clipboard and what starts at login, the network, Bluetooth, the printers and the sound devices, which program opens which kind of file, and, for the system, the accounts of the computer, the keyring, the updates, the language, and the clock with its time zone and the formats of dates and numbers. It is a desktop module, so it starts without Guice and talks to X11. It writes the files the applications and the window manager follow, and it applies some settings by running the X server's own tools.

![Settings: a sidebar of controls, the page of the selected one on the right](images/desktop/settings.jpg)

## What you will learn

- How one window offers a sidebar with a search and, for CDE users, the old row of buttons, from the same pages.
- How the desktop writes the theme and the text size that `ThemeStore` reads in every application, and why it writes atomically.
- How the window manager and the panel hear about a new theme without watching files, and how the window manager follows `window.conf`.
- Applying input settings with `xset`, `xmodmap` and `xrdb`, from pure functions that tests can check.
- Changing the resolution with `xrandr` safely, with a countdown back to the old layout, and how the desktop follows a new screen size.
- How pages that reach the keyring, the package manager and the clock stay testable, and how a user switches off a service of the system without touching a file of a package.
- Pages that act at once on NetworkManager, PipeWire, BlueZ and CUPS, and a Bluetooth pairing agent of your own over D-Bus.
- Changing accounts and groups through a small root helper behind polkit, with the rules in the helper, not in the window.
- Default applications in the freedesktop.org `mimeapps.list`, changing only the user's own lines.
- The computer's clock through `timedatectl`, and formats of dates and numbers apart from the language.
- Desktop shortcuts the window manager grabs from a file, and reading a key combination that another client has grabbed.
- Accessibility with XKB's AccessX controls, Xcursor themes and a high contrast palette.
- Handing the desktop's settings to GTK and Java programs that are already running, through an XSETTINGS daemon.

## Pages, a sidebar and a search

CDE's Style Manager was a row of buttons, each opening a small dialog. That works for a handful of controls, and amadeOS has more of them every release, so Settings shows them in a sidebar in five groups, *Appearance*, *Input and Sound*, *Desktop*, *Network and Devices* and *System*, with the page of the selected control on the right. The controls are an enum, `SettingsCategory`, in CDE's order; each knows its group, whether amadeOS has it yet (a control that is not ready is shown dimmed with a tooltip) and the words a search finds it by:

```java title="amadeos-system · settings/SettingsCategory.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/SettingsCategory.java"
```

The keywords are texts like any other, `category.screen.keywords=screen saver, lock, password, idle, blank`, so a German user finds *Bildschirm* by *Sperre*. Typing into the search field (or ++ctrl+f++) dims the controls that do not match and lists the ones that do; ++enter++ opens the first, ++esc++ clears the search.

![Searching for "lock"](images/desktop/settings-search.jpg)

Each control is a `SettingsPage`, a panel with its controls and two methods: `apply()` saves and applies and returns a line for the status bar, `cancelled()` undoes a preview that was not applied (the screen saver, the bell, the font preview):

```java title="amadeos-system · settings/SettingsPage.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/SettingsPage.java"
```

An exception from `apply` becomes a status line instead of a crash, and the page stays as it is, so the user can correct the value. The window puts a page into a frame of its own: a heading with the control's icon, name and description, the page in a scroll pane, and *Apply* and *Reset* below. Pages are created the first time they are shown and kept, so changes that were not applied wait on their page while the user looks at another one; *Reset* throws the page away and builds it anew from the saved settings.

```java title="amadeos-system · settings/SettingsWindow.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/SettingsWindow.java:page"
```

## The compact view

*View → Compact (CDE controls)* shows the row of CDE instead, built from the same enum:

![The compact view](images/desktop/settings-compact.jpg)

```java title="amadeos-system · settings/SettingsWindow.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/SettingsWindow.java:compact"
```

A button opens the same page in a `ControlDialog` with CDE's three buttons: *OK* applies and closes, *Apply* applies and stays, *Cancel* and the window's close button call `cancelled()`. The pages do not know in which view they are. The chosen view is kept in `~/.config/amadeos/settings.conf`.

The jar has more entry points: `amadeos-settings mouse` opens the window at a control, and `amadeos-settings input` applies the keyboard, mouse and bell settings without a window; the session runs the latter at login from `/etc/amadeos/autostart.d/10-amadeos-input`, and `amadeos-settings display-apply` from `15-amadeos-display` (see *Display* below). The package was called `amadeos-style` before; it `Provides`, `Replaces` and `Conflicts` that name, so an update removes the old package, and a small script `/usr/bin/amadeos-style` still starts Settings.

## Writing the theme

The Color page (in the picture at the top) lists the themes with a swatch each, shows the selected palette as fourteen chips (base, title bars, bevel shades, text and the four workspace colours) and lets the user choose an icon theme with a preview of six icons.

On *Apply* it hands the theme to `ThemeManager` in `base`, the desktop's side of theming:

```java title="amadeos-system · settings/ColorPage.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/ColorPage.java:apply"
```

```java title="amadeos-system · base/theme/ThemeManager.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/base/theme/ThemeManager.java:apply"
```

`ThemeManager` uses the same `ThemeRegistry` as every application, so a custom theme in `~/.config/amadeos/themes` appears in the list too ([chapter 42](42-look.md#custom-themes-themeregistry)). It installs the theme into its own process with `AmadeUI.install`, clears the icon cache, writes the file and tells its listeners. The Settings window is such a listener; they restyle with `AmadeUI.apply`, like any application.

The file is written atomically, a temporary file renamed over the old one:

```java title="amadeos-system · base/theme/ThemeManager.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/base/theme/ThemeManager.java:persist"
```

That matters more here than anywhere else. A dozen programs watch `theme.conf` with a `ConfigWatcher` ([chapter 44](44-settings.md#following-a-file-configwatcher)), and each of them reads it within 150 ms of a change. A file written in place could be read while it holds half an id, and that program would fall back to Warm Motif while the others switch to Dark Slate. A rename is seen as one change from the old content to the new.

## Telling the desktop

The applications watch the file. The window manager and the panel learn it another way: `ColorPage.apply` also sets the property `_AMADEOS_THEME` on the X root window, and both poll that property. The panel reads it twice a second, together with the current workspace and the busy flag it needs anyway, and switches when the id differs from its own:

```java title="amadeos-system · panel-cde/AmadeDesktopPanel.java"
--8<-- "amadeos-system/panel-cde/src/main/java/eu/amadeos/system/panel/cde/AmadeDesktopPanel.java:poll"
```

Why two channels? The window manager and the panel are X11 programs that read root window properties anyway, for the workspace and the busy cursor, so one more property costs them nothing. The applications know nothing of X11 properties and rely on the file alone.

!!! note "Programs read, the desktop writes"
    `ThemeStore` in amade-commons has no method to write a theme, and `ThemeManager` in `base` has one. That split is the whole design: one program decides, everyone else follows ([chapter 42](42-look.md#following-the-desktop-themestore)).

## Keyboard, mouse and bell

Keyboard repeat and click, mouse handedness, double-click time and acceleration, and the bell are settings of the X server. Settings does not set them through Xlib calls. It runs the X server's standard tools from `x11-xserver-utils`, which every X desktop has: `xset` for repeat, click, acceleration and the bell, `xmodmap` for the button order of left-handed use, `xrdb` for the double-click time that X toolkits, AWT included, read at start.

The translation from settings to commands is a pure function, so tests check the command lines without an X server:

```java title="amadeos-system · settings/input/XCommands.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/input/XCommands.java:keyboard"
```

`InputApplier` runs the commands and reports the ones that failed. The settings themselves are stored in `~/.config/amadeos/input.conf` with `PropertiesFile` from amade-commons ([chapter 44](44-settings.md#settings-files-propertiesfile)). A broken file gives the defaults, never an exception at login.

!!! tip "Tip: settings that survive a restart of the X server"
    Settings applied with `xset` live in the X server and are gone at the next login. That is why the session runs `amadeos-settings input` at every start: the file is the truth, the X server's state is a copy of it.

## Keyboard Shortcuts: keys the window manager grabs

![Keyboard Shortcuts: the desktop's keys by group, own commands at the end](images/desktop/settings-shortcuts.jpg)

A key that works in every program cannot be read by a program: the X server sends key events to the window with the focus. The window manager takes the keys it wants beforehand with a **passive grab**, `XGrabKey` on the root window ([chapter 66](66-window-switcher.md#a-key-for-the-whole-desktop)). Until now each key was a field and a grab of its own in the window manager. The Keyboard Shortcuts page turns them into data: an enum of actions in `base`, with the keys out of the box,

```java title="amadeos-system · base/shortcuts/ShortcutAction.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/base/shortcuts/ShortcutAction.java:actions"
```

and a file, `~/.config/amadeos/shortcuts.conf`, that holds only what the user changed: `terminal=Super+Return`, `search=none` for a shortcut that is off, and the user's own commands as `custom.1.name`, `custom.1.command`, `custom.1.keys`. A file of differences lets a later release change a default for everyone who kept it. A `KeyCombo` is X's modifier mask (Shift, Control, Mod1 for Alt, Mod4 for Super) and a keysym name, written `Ctrl+Alt+T`; the page shows it in the user's language, `Strg+Alt+T` in German.

The window manager turns the file into grabs. The mapping from key names to key codes is a function argument, so a test needs no X server:

```java title="amadeos-system · wm/x11/ShortcutKeys.java"
--8<-- "amadeos-system/wm/src/main/java/eu/amadeos/system/wm/x11/ShortcutKeys.java:shortcut-keys"
```

A `ConfigWatcher` on `shortcuts.conf` hands a change to the event thread, which lets go of the old grabs and takes the new ones, each with Num Lock and Caps Lock in the four combinations:

```java title="amadeos-system · wm/x11/X11WindowManagerService.java"
--8<-- "amadeos-system/wm/src/main/java/eu/amadeos/system/wm/x11/X11WindowManagerService.java:grab-shortcuts"
```

Ctrl+Alt+V used to be the clipboard manager's own grab. Two clients cannot grab the same key (the second gets `BadAccess`), so a shortcut that the user can move has to live in one place: the window manager now runs `amadeos-clipboard --show`, which reaches the running clipboard manager as a command. Three keys stay fixed in the window manager and appear greyed in the list: Alt+Tab and Alt+Shift+Tab, which need the release of Alt, and Ctrl+Alt+Delete for the Task Manager, the way out for a user who has changed every other key.

### Reading keys that someone else has grabbed

The dialog that asks for new keys has a problem: the keys the user wants to press are likely grabbed already. Press Super+L in a Swing window and the screen locks; the window never hears of it. A passive grab loses against an **active grab**, though: while a client holds the whole keyboard with `XGrabKeyboard`, every key goes to that client. AWT does not offer that, so the capture opens an X connection of its own, grabs the keyboard there and reads the key presses until a key that is not a modifier comes:

```java title="amadeos-system · settings/KeyCapture.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/KeyCapture.java:capture"
```

`XkbKeycodeToKeysym` with level 0 gives the key without Shift, so Shift+1 is stored as `Shift+1`, not `!`, the same keysym the window manager looks up with `XStringToKeysym`. When the keyboard cannot be grabbed (another program holds it), the dialog falls back to its own AWT key events, which then miss the grabbed keys.

!!! warning "Pitfall: a modal dialog and a keyboard grab"
    Always let go of the grab, also when the dialog is closed with the mouse: the capture polls `XPending` and checks for an interrupt instead of blocking in `XNextEvent`, and ungrabs in `finally`. A program that dies with the keyboard grabbed takes the keyboard with it until the X server notices the closed connection.

Before the keys are taken, the page checks them: a key without Ctrl, Alt or Super must be a function key, Print or a multimedia key, because a grabbed plain letter would never reach a program again; keys another shortcut has are taken from it after asking.

## Accessibility: AccessX and a palette

![Accessibility with the high contrast palette, white on black](images/desktop/settings-high-contrast.jpg)

The keyboard aids are part of the X server's keyboard extension, XKB: *AccessX* has sticky keys, slow keys, bounce keys and mouse keys built in. The page switches them with `xkbset`, the command-line front end of `XkbSetControls`:

```java title="amadeos-system · settings/input/XCommands.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/input/XCommands.java:accessibility"
```

AccessX switches its features off again after two idle minutes, a protection for shared computers; `xkbset exp =sticky …` keeps them.

High contrast is a palette like the others: `high-contrast-dark` and `high-contrast-light` in `/etc/amadeos/themes`, applied with `ThemeManager.applyTheme`, so the window manager, the panel and every application follow it as in [Writing the theme](#writing-the-theme). The page remembers the palette from before in `accessibility.conf` and goes back to it on *Off*. Whether high contrast is on is read from the current palette, not from the file, so choosing another palette on the Color page simply switches it off.

!!! note "A high contrast palette tests the look"
    Black as the base colour showed a bug that no other palette had: Swing's basic look etches the text of a disabled check box in a brighter and a darker shade of the background, and black has neither. `AmadeUI` now draws it in the palette's inactive text colour ([chapter 42](42-look.md#the-cde-look-for-swing-amadeui)). Try a new component in both high contrast palettes.

## The mouse pointer: Xcursor themes

![The Mouse page with the pointer list and its preview](images/desktop/settings-mouse.jpg)

The pointer started on the Accessibility page as three choices and moved to the Mouse page as a list of every installed cursor theme. `CursorThemes` looks where `libXcursor` looks (`~/.local/share/icons`, `~/.icons`, `/usr/share/icons`, `/usr/share/pixmaps`), takes every folder with `cursors/left_ptr` and leaves out `default`, which only points to another theme. For the preview it reads the Xcursor files itself; the format is small enough:

```java title="amadeos-system · settings/input/CursorThemes.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/input/CursorThemes.java:xcursor-file"
```

The choice goes to the X server through the Xcursor resources:

```java title="amadeos-system · settings/input/XCommands.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/input/XCommands.java:pointer"
```

Three details matter. The pointer is not a setting of the X server but of `libXcursor` in every client: a program reads `Xcursor.theme` and `Xcursor.size` from the resource database when it connects and makes its cursors from them, so on its own a change reaches only programs started afterwards. And installing a cursor theme such as `dmz-cursor-theme` makes it the system's default cursor theme (`/usr/share/icons/default/index.theme`, the `x-cursor-theme` alternative); `amadeos-settings` registers its own theme, `amadeos-classic`, with a higher priority, so the classic pointer stays.

The first test in a real session showed what "on its own" means: the pointer turned white over the desktop and stayed black over every window. The fix comes from the X server's XFixes extension. A cursor loaded from a theme carries its name (`left_ptr`, `xterm`, …), and `XFixesChangeCursorByName` gives every cursor of that name, in every program, a new image. The window manager watches the root window's `RESOURCE_MANAGER`; when `xrdb` rewrites it, it hands the new theme and size to its own `libXcursor`, which otherwise keeps what it read at connection time, loads each name and swaps it:

```java title="amadeos-system · wm/x11/X11WindowManagerService.java"
--8<-- "amadeos-system/wm/src/main/java/eu/amadeos/system/wm/x11/X11WindowManagerService.java:pointer-reload"
```

Cursors from X's cursor font have no name, so XFixes cannot reach them. That is why `amadeos-classic` is not an empty theme but X's own cursors written as Xcursor files: `settings/art/classic-cursors.py` reads each shape back with `XFixesGetCursorImage` on a server without a theme and writes it at 24, 32, 48 and 64 pixels, so the classic pointer has names and four sizes too. Only cursors a program builds from its own image (`Toolkit.createCustomCursor`) stay as they are.

The third detail came with the first real laptop. Without `Xcursor.size`, `libXcursor` derives a size from `Xft.dpi` or, without that either, from the screen: the shorter side divided by 48. On a 2560 × 1600 screen that is 33, so the classic theme's doubled 32-pixel pictures were drawn, a blocky pointer twice the intended size. `amadeos-settings input` therefore sets the resources at every login, also when the user never chose a pointer.

GTK does not ask the X resources alone. It takes the pointer from the XSETTINGS daemon (next section) and, when none runs, reads `gtk-cursor-theme-name` and `gtk-cursor-theme-size` from `settings.ini`, so *Apply* sets these two keys in the `[Settings]` group of `~/.config/gtk-3.0` and `gtk-4.0` and leaves the other lines alone; Flatpak programs ask the GNOME settings through the settings portal, which `gsettings` sets without complaint when it is missing:

```java title="amadeos-system · settings/input/ToolkitPointerFiles.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/input/ToolkitPointerFiles.java:gtk-settings"
```

## GTK and Java programs: an XSETTINGS daemon

Programs of other toolkits do not read `theme.conf`. On the X server they share one channel for desktop settings, the *XSETTINGS* protocol: a daemon owns the selection `_XSETTINGS_S0` and publishes a list of named values in a property of its window; GTK 3 and 4, Java's AWT and Qt with its GTK platform theme read the list at start and listen for changes. amadeOS ran no such daemon for a long time. The consequences were small but everywhere: Swing drew text without smoothing until the launchers got `-Dawt.useSystemAAFontSettings=on` ([chapter 50](50-packaging.md)), GTK programs stayed light under a dark desktop, and `settings.ini` reached only programs started afterwards.

The session now runs `xsettingsd`, a daemon of 80 KB that reads its values from a text file and reloads it on `SIGHUP`. `/etc/amadeos/autostart.d/12-amadeos-xsettings` first lets `amadeos-settings xsettings` write `~/.config/amadeos/xsettingsd.conf`, then keeps the daemon running; it gives up when another XSETTINGS manager already owns the display. The values come from the Settings' own files, gathered in a pure record:

```java title="amadeos-system · settings/xsettings/ToolkitSettings.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/xsettings/ToolkitSettings.java:xsettingsd"
```

The GTK theme follows the colours of the look. GTK has Adwaita and its high contrast themes built in; the name `Adwaita-dark` it finds only with the small package `gnome-themes-extra-data`, whose GTK 3 theme is a single line that loads GTK's built-in dark Adwaita:

```java title="amadeos-system · settings/xsettings/ToolkitSettings.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/xsettings/ToolkitSettings.java:gtk-theme"
```

`XSettingsSync.update()` writes the file through a temporary one, so the daemon never reads half of it, sets the same keys in GTK's `settings.ini` for the time no daemon runs, tells GTK 4 and the desktop portals through `gsettings` whether to be dark, and signals the user's own daemon:

```java title="amadeos-system · settings/xsettings/XSettingsSync.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/xsettings/XSettingsSync.java:update"
```

Settings calls it after every change a toolkit follows: a `ThemeManager` listener covers the palette, the look and the font size, `InputApplier` the pointer and the double-click time. An open GTK window then switches between light and dark and takes the new font size while the user watches; a running Java program sees the new values as desktop properties (`gnome.Net/ThemeName`, `awt.font.desktophints`). `settings.ini` stays as the fallback, but while the daemon runs its values win for every key it has, and a key it leaves out falls back to GTK's default, not to the file. That is why the record carries every key the desktop cares about, and the test checks the whole file.

The daemon also carries part of the scale for screens with many pixels, but only part of it: the next section explains why.

## Backdrop and screen

The **Backdrop** page paints the root window: an image (fill, fit, stretch, tile or centre), a plain colour, or one of CDE's pattern backdrops, X bitmaps coloured with the backdrop colour of the theme. `WallpaperManager` in `base` stores the choice in `~/.config/amadeos/wallpaper.conf` and exports the picture as the root pixmap, so that programs with transparent windows see it too.

As in CDE, each workspace can have a backdrop of its own. The page opens on the current workspace, which it reads from `_NET_CURRENT_DESKTOP`, and lists the four under the names the Front Panel published in `_NET_DESKTOP_NAMES` ([chapter 63](63-front-panel.md#workspace-names)), with *All workspaces* first. The file keeps the common backdrop as before (`wallpaper`, `mode`, `color`) and the same three keys under `workspace.2.` for each workspace with one of its own; `WallpaperManager.backdropOf(int)` returns a `Backdrop` record, falling back to the common one. Settings paints the root window only when the workspace it changed is the current one. The window manager does the rest at each switch: it reads the file anew, because Settings is another program, renders each backdrop once into a server pixmap and from then on only swaps pixmaps:

```java title="amadeos-system · wm/x11/X11WindowManagerService.java"
--8<-- "amadeos-system/wm/src/main/java/eu/amadeos/system/wm/x11/X11WindowManagerService.java:backdrop"
```

The `Backdrop` record is the key of the cache: when the user picks another picture, scaling or colour for a workspace, its record changes, the next switch renders the new one and the pixmap nobody uses any more is freed. *Refresh Desktop* in the root menu empties the cache, for a picture that changed on disk under the same name.

The **Screen** page sets the screen saver of the session module: which saver (Qix, Swarm, Starfield, Floating Logo, Lava Lamp, Blank), after how many minutes it starts and whether it locks. The page previews the chosen saver while it is shown, and *Test* runs it on the whole screen. The **Power** page next to it, for screen off, suspend, lid, power button and battery, has a chapter of its own ([chapter 68](68-power.md)).

### A saver module: the lava lamp

Each saver is a `SaverModule` in the session module's `screen.modules` package; `SaverModules.ALL` lists them for the page and the daemon. The same `SaverCanvas` runs a module full screen and in the page's preview, with a Swing `Timer` at about 30 frames per second, so a module has to cope with any size, down to one pixel:

```java title="amadeos-system · session/screen/modules/SaverModule.java"
--8<-- "amadeos-system/session/src/main/java/eu/amadeos/system/screen/modules/SaverModule.java"
```

`LavaLampModule` shows what to do when every pixel counts. Its wax is a field of metaballs: each blob adds `(1 - d²/R²)²` within its reach, the pool at the bottom adds a band with a slowly moving surface, and wax is wherever the sum passes 0.5. Blobs carry a temperature: the bottom warms them, the top cools them, and the temperature sets the speed, so they rise and sink at their own pace. Computing the field for every screen pixel would cost too much in QEMU, so the module computes it on a grid of at most 320 columns into the `int[]` of a `BufferedImage` and draws that image once, scaled with bilinear interpolation. Wax has soft edges anyway; the field costs about a millisecond per frame, whatever the screen size. For the same reason it does not ask for `halfSize()`: it already draws small.

The lava lamp is the first module with a setting of its own, its colours (`LavaColors`: Classic, Ocean, Lime, Rose, Amber and Changing, which turns round the colour wheel). `ScreenSettings` carries the id as `lavaColors` (`saver.lava.colors` in `screen.conf`), `SaverModules.create(id, lavaColors, random)` hands it to the module, and the page shows the *Colours* list under the preview only while *Lava Lamp* or *Random* is chosen. A module with more settings than that would get a settings record of its own rather than more fields in `ScreenSettings`.

## Font: one number for every program

The *Font* page offers seven sizes, from *Smallest* to *Largest*, with a preview in the fonts of the look. *Apply* hands the number to `ThemeManager.applyFontSize`, which keeps it in the theme value, installs it in its own process and writes `~/.config/amadeos/font.conf` atomically, like the theme. Every program built on amade-commons reads the file with `ThemeStore` and scales the fonts of its look by the same factor ([chapter 42](42-look.md#text-size-fontscale)), so the change needs no code in the applications.

![The Font page](images/desktop/settings-font.jpg)

The window manager's title bars and the Front Panel keep their size on purpose: the panel's slots and the frames are drawn to a fixed grid, and the desktop around a larger text stays where the user knows it.

## Window: settings the window manager follows

The *Window* page sets CDE's window behaviour: whether a click or the pointer makes a window active, whether the active window comes to the front, and whether a moved window shows its contents or an outline.

![The Window page](images/desktop/settings-window.jpg)

The settings are a record in `base`, so that Settings and the window manager share it:

```java title="amadeos-system · base/window/WindowSettings.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/base/window/WindowSettings.java"
```

`WindowSettingsStore` reads and writes `~/.config/amadeos/window.conf` (`focus=click` or `pointer`, `raise.when.active`, `move.contents`), with the defaults for a missing or broken file. The window manager reads the store at start and follows the file with a `ConfigWatcher` ([chapter 44](44-settings.md#following-a-file-configwatcher)), so *Apply* takes effect on the next click. With pointer focus it selects `EnterNotify` on each frame and makes the window under the pointer active, ignoring the crossings caused by a move, a grab or a child window. A click into a window raises it only if *Raise window when made active* is on; a click on the title bar always does. With *Show contents during move*, the drag moves the frame itself with `XMoveWindow` instead of drawing the XOR outline CDE used.

## Display: the monitors through xrandr

The *Display* page sets the resolution, refresh rate and rotation of each monitor, which monitors are on, where they stand next to each other and which is the primary one. Like the input settings, it does not talk to the X server's RandR extension through native calls. It runs `xrandr`, from the same `x11-xserver-utils` package, and keeps the pieces apart so that tests need no monitor:

![The Display page](images/desktop/settings-display.jpg)

- `Xrandr.parse` reads the text of `xrandr --query` into `Output` records: the connector, whether a monitor is connected and on, its place, its current mode and rotation, its size in millimetres and the `DisplayMode`s it offers with their refresh rates (`*` marks the current one, `+` the one the monitor asks for, sometimes separated by a space). The geometry in the header line is after rotation, so a monitor turned left reports `1080x1920`; the record keeps the mode before rotation and `OutputSetting.screenWidth()` turns it again.
- `Xrandr.command` writes the opposite direction, one call for all monitors:

```java title="amadeos-system · base/display/Xrandr.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/display/Xrandr.java:command"
```

One call matters: two monitors that change places in two calls would overlap in between, and X refuses a layout in which two CRTCs need more screen than it has. The positions are moved so the leftmost and topmost monitor start at 0,0, whatever the user dragged.

- `DisplayApplier` runs `xrandr` like `InputApplier` runs `xset`, with a protected `run` that a test replaces by a fake xrandr that answers `--query` with the layout it was last given.

### Apply, then ask

A wrong resolution can leave the user with a black monitor and no way to click *Cancel*. Every desktop answers this the same way, and so does this page: *Apply* sets the new layout, then asks whether to keep it, and without an answer the old layout comes back after 15 seconds. Only a kept layout is saved:

```java title="amadeos-system · settings/DisplayPage.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/DisplayPage.java:apply"
```

The question is a `KeepQuestion` the page asks, a modeless dialog with a Swing `Timer` by default; a test sets one that answers at once. `apply()` returns `null`, so the status line waits for the answer instead of saying *applied* too early.

`DisplaySettingsStore` keeps one layout per set of connected monitors in `~/.config/amadeos/display.conf`, the key being their sorted names, `eDP-1+HDMI-1.HDMI-1=1920x1080 60.00 1920 0 normal primary`. A laptop then has one layout at the desk and another on the road. At login `amadeos-settings display-apply` asks xrandr which monitors are connected and sets the layout kept for exactly those, or nothing.

### The desktop follows a new size

Changing the resolution changes the size of the root window, and the window manager, the backdrop and the Front Panel had read it once at start. RandR tells every client that selected `StructureNotifyMask` on the root with a `ConfigureNotify` for the root window, and the window manager already selects it. It takes the new size from the event, because Xlib's `DisplayWidth` keeps the size the connection was opened with:

```java title="amadeos-system · wm/x11/X11WindowManagerService.java"
--8<-- "amadeos-system/wm/src/main/java/eu/amadeos/system/wm/x11/X11WindowManagerService.java:resize"
```

The Front Panel is a Swing window and gets no such event for the root. It checks the screen size in the poll it runs twice a second anyway (see *Telling the desktop* above) and places itself again when it differs. `X11EwmhHelper.screenWidth()` asks the server for the root window's geometry for the same reason the window manager reads the event:

```java title="amadeos-system · panel-cde/AmadeDesktopPanel.java"
--8<-- "amadeos-system/panel-cde/src/main/java/eu/amadeos/system/panel/cde/AmadeDesktopPanel.java:place"
```

!!! tip "Testing under Xvfb"
    Xvfb offers RandR with one mode only, so a test cannot switch resolutions. It can shrink the screen: `xrandr --fb 320x240` makes the root smaller (with an error about the CRTC, which is expected), and the window manager's integration test checks that a window moves back onto the smaller screen.

All monitors together still form one root window, so a maximized window covers all of them. Maximizing on one monitor needs the window manager to know the monitors' rectangles, which `xrandr --listmonitors` or RandR's `XRRGetMonitors` provide; see the exercises.

### Scale: a whole factor and a font resolution

Laptops with 2560 × 1600 pixels on 16 inches have about 190 pixels per inch, twice the 96 that desktop toolkits assume, and everything comes out half as large. The *Scale* section of the page makes it larger again, but X11 sets the rules. GTK takes `Gdk/WindowScalingFactor` only as a whole number, and Java on X11 too: under Xvfb with Java 25, `-Dsun.java2d.uiScale=1.5` gives a default transform of 1.0, only 2 and 3 change anything. A scale is therefore two numbers, a whole factor for windows, frames, panels and pictures and a font resolution for the rest, computed by a record in `base`:

```java title="amadeos-system · base/display/DisplayScale.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/display/DisplayScale.java:factor"
```

*Automatic*, the default in `~/.config/amadeos/scale.conf`, asks `xrandr` for the primary monitor's size in millimetres:

```java title="amadeos-system · base/display/DisplayScale.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/display/DisplayScale.java:automatic"
```

Each toolkit gets its part on its own channel. Firefox, Chromium, Electron, Qt and LibreOffice read `Xft.dpi` from the X resources and scale as a whole from it, fractions included. GTK gets the factor and the two resolutions from the XSETTINGS daemon of the previous section, which is why GTK windows change at once. Java has no such channel: `amadeos-session` evaluates `amadeos-settings scale-env` before it starts the window manager, which sets `Xft.dpi` and prints the variables, among them `JDK_JAVA_OPTIONS`, the variable every `java` launcher reads:

```java title="amadeos-system · settings/xsettings/ScaleEnvironment.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/xsettings/ScaleEnvironment.java:exports"
```

A Swing program needs nothing more: at factor 2 it lays out and paints in units of two pixels. The desktop's own programs need two corrections where they meet the X server, which counts screen pixels. A panel places its windows from the root window's size and reserves its edge with a strut; `X11EwmhHelper` hands it the size in Swing's units and turns the strut back into pixels:

```java title="amadeos-system · base/x11/X11EwmhHelper.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/base/x11/X11EwmhHelper.java:logical-size"
```

The window manager draws the frames itself, with Xlib, into pictures it puts on the frame windows, so `uiScale` does not reach them. `ScaledDecorationTheme` wraps a frame style: `ScaledFrameMetrics` divides the positions of a click by the factor before the style tests them and multiplies the rectangles it returns, and the painting goes through a scaled `Graphics2D`, so the title stays a sharp font and no picture is enlarged:

```java title="amadeos-system · wm/decoration/ScaledDecorationTheme.java"
--8<-- "amadeos-system/wm/src/main/java/eu/amadeos/system/wm/decoration/ScaledDecorationTheme.java:paint"
```

A change of the scale reaches GTK at once and the rest at the next login: the window manager, the panels and every running Java program read their factor when they start. The page says so in its status line when the factor changed.

The lock screen needs nothing of its own: `amadeos-lock` is started inside the session, so its `java` reads the same `JDK_JAVA_OPTIONS`. The login screen runs before any session, as root, so the display manager decides itself. After it has set the monitor layout of the user who logged in last, it takes that user's `scale.conf` (a regular file only, never a link) or, for *Automatic* and an unknown user, the automatic scale of the monitors, and sets the property before AWT starts; AWT reads it once:

```java title="amadeos-system · dm/session/LoginMonitors.java"
--8<-- "amadeos-system/dm/src/main/java/eu/amadeos/system/dm/session/LoginMonitors.java:login-scale"
```

The login box goes on the primary monitor, whose rectangle `xrandr` gives in screen pixels; the display manager divides it by the factor before it places the window. A factor set this way stays for the life of the process, so the login screen shows the scale of the last user from the next start of the computer on.

## Workspaces and Front Panel: files the panel follows

The *Workspaces* page names the four workspaces, the *Front Panel* page chooses an analog or a digital clock, whether the network and updates cells are shown, and whether the busy light shows disk and network activity. Neither page talks to the panel. They write `workspaces.conf` and `panel.conf`, and the panel follows both files with one `ConfigWatcher`, as the window manager follows `window.conf`. The settings of the panel are a record in `base`, beside the store that reads and writes them:

```java title="amadeos-system · base/panel/PanelSettings.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/base/panel/PanelSettings.java"
```

The panel had a file of its own for the clock, `clock.conf`, written by the clock's context menu. `PanelSettingsStore` reads it when `panel.conf` has no clock yet, and the menu now writes `panel.conf`, so the page and the menu always agree. For the workspace names the panel stays the only writer of `_NET_DESKTOP_NAMES` ([chapter 63](63-front-panel.md#workspace-names)): when `workspaces.conf` changes, it reloads the names and publishes them again, and Settings never touches the root window.

## Startup: switching off without changing a package

The session runs the scripts of `/etc/amadeos/autostart.d` at login. They belong to packages, and a user must not edit them. So the Startup page writes the names of the scripts the user switched off into `~/.config/amadeos/startup.conf` (`disabled=40-amadeos-clipboard`), and `amadeos-session` skips them. Some scripts the desktop cannot do without, the input settings, the polkit agent and the screen lock; the page shows them checked and greyed out.

![The Startup page](images/desktop/settings-startup.jpg)

The user's own programs follow the freedesktop.org autostart convention: a desktop entry in `~/.config/autostart/` per program, the folder other desktops use too. *Add…* copies the entry of an installed program there, *Remove* deletes the copy. After the scripts, the session runs `amadeos-session autostart`, which launches the entries with `XdgDesktopEntry.launch()`, so field codes such as `%U` are handled like a start from the Front Panel, and skips entries whose program is gone.

## The System pages: keyring, packages and clock

*Passwords*, *Updates* and *Date and Time* reach beyond the files of the user: the login keyring on the session bus, the package manager through `pkexec`, the computer's clock through `timedatectl`. The window gets all of that as one record, so a test hands in stand-ins and never needs a keyring, apt or root:

```java title="amadeos-system · settings/SystemAccess.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/SystemAccess.java"
```

The keyring is an interface in the session module, which already depends on dbus-java for the polkit agent:

```java title="amadeos-system · session/keyring/Keyring.java"
--8<-- "amadeos-system/session/src/main/java/eu/amadeos/system/keyring/Keyring.java"
```

![The Passwords page](images/desktop/settings-passwords.jpg)

`SecretServiceKeyring` reads the default collection's `Locked` and `Items` properties through the freedesktop.org Secret Service, and locks with its `Lock` method. The Secret Service has no method to unlock with a password or to change one: a client asks for a *prompt*, and the keyring shows its own window. amadeOS wants the question in its own Motif dialog, so for these two it uses GNOME Keyring's own interface, `UnlockWithMasterPassword` and `ChangeWithMasterPassword`. The password travels as a Secret Service secret in a `plain` session on the user's own session bus, and the byte array is overwritten as soon as the call returns. A wrong password comes back as an error, which the page shows on its status line.

All three pages do their work in a `SwingWorker`: reading the keyring, asking apt for the waiting updates, switching automatic security updates (which asks for the administrator's password) and changing the clock. `apply()` returns a status line such as *saving…* at once, and the worker puts the result there when it is done.

## Devices: pages that act at once

Most pages collect changes and save them on *Apply*. The device pages do not: joining a WLAN, choosing a loudspeaker, pairing a mouse or adding a printer happens in the system the moment the user clicks, and there is nothing to keep back. `SettingsCategory.immediate()` names them, *Sound*, *Bluetooth* and *Printers*; the sidebar view hides *Apply* and *Reset* for them, and `ControlDialog` in the compact view offers only *Close*. The Network page is both: its *Connections* tab acts at once, its *Proxy* tab waits for *Apply* as before. They live in a new group, *Network and Devices*, with *Sound* in *Input and Sound*.

Each page gets its backend from `SystemAccess` (above), as an interface, so `DevicePagesTest` builds all four with the fakes of `FakeDevices` and never needs NetworkManager, PipeWire, BlueZ or CUPS. Each backend talks to the system the way the rest of amadeOS already does:

| Page | Interface | Implementation | Talks to |
|---|---|---|---|
| Network, *Connections* | `NetworkService` (`base`) | `NmcliNetworkService` | NetworkManager through `nmcli`, like the network cell |
| Sound | `SoundService` (`base`), `SoundCheck` | `PactlSoundService`, `PulseSoundCheck` | PipeWire through `pactl`, `paplay` and `parec`, like the sound cell ([chapter 63](63-front-panel.md#the-sound-cell)) |
| Bluetooth | `BluetoothService` (`base`) | `BluezBluetoothService` | `bluetoothd` on the system bus, with dbus-java |
| Printers | `PrinterService` | `CupsPrinterService` | CUPS through `CupsClient` of the print module (IPP) and `lpadmin`, `lpinfo`, `lpoptions`, `lp` |

All calls run off the event dispatch thread, and each page shows *busy* while one is out, so a slow `nmcli --wait` or a pairing that waits for the user never freezes the window. The pages read their state again after every action, and the Bluetooth page also follows the signals of BlueZ.

![The Network page with its Connections tab](images/desktop/settings-network.jpg)

### Network: the rest of nmcli

`NetworkService` grew default methods for the page: `devices()` lists the wired and wireless devices, `details(device)` parses `nmcli device show` into a `DeviceDetails` record (addresses, gateway, DNS, hardware address, speed), and `connectHidden(ssid, password)` joins a network that does not announce itself with `nmcli device wifi connect … hidden yes`. As in the cell, the password is an argument of `nmcli`, briefly visible in the process list; the ROADMAP keeps a D-Bus client as the fix.

### Sound: profiles and a test tone

![The Sound page](images/desktop/settings-sound.jpg)

Beyond the cell, the page sets the volume of any device (`set-sink-volume` with the device's name instead of `@DEFAULT_SINK@`), up to 150 %, and the *profile* of each card, which decides whether HDMI or the analog jacks, or for a Bluetooth headset good sound or the microphone, are offered. `Pactl.parseCards` reads `pactl list cards`; a profile line looks like `output:hdmi-stereo: Digital Stereo (HDMI) Output (sinks: 1, sources: 0, priority: 5900, available: no)`, and descriptions may contain parentheses themselves, so the parser takes the last bracket that starts with `sinks:`, `sources:` or `priority:`. Profiles that are not available, an HDMI port with no screen, stay in the list but are marked.

`PulseSoundCheck` builds a short WAV of two soft rising tones, on the left, the right or both channels, writes it to a temporary file and plays it with `paplay --device=<sink>`. The level meter starts `parec` on the chosen source with raw 16-bit samples at 8000 Hz and shows the loudest sample of each tenth of a second; the process ends when the page is hidden.

### Bluetooth: an agent of our own

![The Bluetooth page](images/desktop/settings-bluetooth.jpg)

BlueZ has no command line that a program should parse, `bluetoothctl` is interactive, so the page speaks D-Bus like the polkit agent of the session. `BluezObjects` turns `GetManagedObjects` of `org.bluez` into `BluetoothStatus`: the adapter (`Adapter1`) and the devices (`Device1`) with their name, icon, paired, connected and, from `Battery1`, the charge. The Front Panel uses the same service, so it is in `base`, and `base` depends on dbus-java now.

Pairing needs an *agent*: bluetoothd asks it to compare a number, to show a passkey to type on a keyboard, or for a PIN. Desktops register one for the session; amadeOS has none running, so the page registers its own for the length of one pairing, with the capability `KeyboardDisplay`:

```java title="amadeos-system · base/bluetooth/BluezBluetoothService.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/base/bluetooth/BluezBluetoothService.java:pair"
```

`Pair` is called asynchronously with a timeout of 90 seconds, because it returns only when the user has answered on both devices; when the time is up, `CancelPairing` ends it. A paired device is set `Trusted`, so headphones switched on later connect by themselves. The agent itself only forwards the questions to a `PairingAgent`, which the page implements with Motif dialogs:

```java title="amadeos-system · base/bluetooth/BluezBluetoothService.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/base/bluetooth/BluezBluetoothService.java:agent"
```

A refusal goes back to bluetoothd as a D-Bus error. dbus-java names the error after the exception class, so `org.bluez.Error.Rejected` is a class `Rejected` nested in `org.bluez.Error`, in a package of that name in `base`.

### Printers: driverless only

![The Printers page](images/desktop/settings-printers.jpg)

The list comes from CUPS over IPP, through `CupsClient` of the print module, the same code as the Print Manager. Everything that changes CUPS goes through its own tools, which members of the group `lpadmin` may run without a password:

```java title="amadeos-system · settings/printers/Lpadmin.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/printers/Lpadmin.java:commands"
```

`lpinfo --include-schemes dnssd` finds the printers announced in the network and the USB printers that `ipp-usb` makes look like network printers; `lpadmin -m everywhere` asks the printer itself for its abilities and writes a PPD from the answer. So the page needs no driver database, and printers that need a driver are left to the CUPS web pages. A typed host becomes `ipp://host/ipp/print`, the path of IPP Everywhere. The defaults for paper and two-sided printing are `lpadmin -o PageSize-default=…` and `Duplex-default=…`, which every program's print dialog starts from.

## Users and Groups: a root helper of our own

![The Users tab](images/desktop/settings-users.jpg)

The *Users and Groups* page (group *System*, `immediate()` like the device pages) lists the people's accounts and the permission groups, and adds, removes and changes them. Reading needs no rights: `UserFiles` parses `/etc/passwd` and `/etc/group`, which every user may read, and keeps the accounts with a user ID from 1000 to 59999, Debian's range for people; `loginctl list-users` says who is logged in. Whether an account is *disabled* would be in `/etc/shadow`, which only root reads, so a disabled account also gets the shell `/usr/sbin/nologin`, and the page reads that.

Writing needs root. amadeOS could use AccountsService, the D-Bus service of GNOME and KDE, but it knows nothing about groups other than the administrators, and the page needs all of them. So the page does what Software does ([chapter 64](64-software.md)): a short bash script, `/usr/libexec/amadeos-users`, does the work with the shadow tools, and `pkexec` runs it as root after polkit asked for an administrator's password. The polkit action `eu.amadeos.users.manage` says `auth_admin_keep`, so a second change within a few minutes asks no more; the Motif polkit agent of the session shows the prompt.

```bash title="amadeos-system · settings/packaging/root/usr/libexec/amadeos-users"
--8<-- "amadeos-system/settings/packaging/root/usr/libexec/amadeos-users:commands"
```

The rules are in the helper, not in the window, because anyone may run `pkexec /usr/libexec/amadeos-users` from a terminal: it touches only people's accounts, only the permission groups of a fixed list and the groups made on the computer, and it refuses to remove or disable the account that called it (`PKEXEC_UID`), to take away the last administrator and to remove a logged-in user. The page disables the same buttons, but only as a courtesy. Passwords go to the helper on standard input, never as arguments, which every user can read in the process list. The answer is one line, `@@done` or `@@error ID MESSAGE`, and exit code 2 for a refusal; `SystemUsers` turns it, and pkexec's own 126 (prompt closed) and 127 (not authorized), into a `UserException` with a reason the page can translate:

```java title="amadeos-system · settings/users/SystemUsers.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/users/SystemUsers.java:helper"
```

The own password is the exception: it does not need an administrator, but the current password. The page runs `passwd` as the user and writes the current password and the new one twice to its standard input; `passwd` reads PAM's questions from there when it is not on a terminal. That way PAM checks the old password, and `pam_gnome_keyring` in Debian's `common-password` changes the login keyring with it. `passwd` runs with `LC_ALL=C.UTF-8`, so its "Authentication token manipulation error" can be recognised as a wrong current password.

`UsersPageTest` runs the page against `FakeUsers`, a family computer kept as lines of `/etc/passwd` and `/etc/group`, and `UserFilesTest` runs the helper itself with `AMADEOS_USERS_RUN=echo`, which checks every rule but only prints the commands it would run.

## Default Applications: one line per type

![The Default Applications page](images/desktop/settings-applications.jpg)

Which program `xdg-open` starts for a PDF or a `mailto:` link is not an amadeOS invention: the freedesktop.org *MIME Applications* specification keeps it in `mimeapps.list` files, the user's in `~/.config/mimeapps.list`, the system's in `/etc/xdg/mimeapps.list` and the `applications` folders. The first file whose `[Default Applications]` names an installed program for the type wins. Firefox, LibreOffice and `xdg-mime default` write the same file, so the page must not rewrite it from scratch. `MimeApps` in base touches only the lines of the types it is given, and keeps everything else, comments and other sections included:

```java title="amadeos-system · base/xdg/MimeApps.java"
--8<-- "amadeos-system/base/src/main/java/eu/amadeos/system/base/xdg/MimeApps.java:set"
```

The page does not offer one list per MIME type, which would be hundreds, but one per *role*: web browser, mail, folders, text, documents, pictures, PDF, e-books, music, videos, calendar and contacts. The first type of a role decides which programs are offered (those whose desktop entry lists it in `MimeType=`) and which one is the default now:

```java title="amadeos-system · settings/ApplicationsPage.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/ApplicationsPage.java:roles"
```

On *Apply*, a program is written for the role's types it declares, so choosing the Image Editor for pictures does not send BMP files to a program that cannot read them. Choosing amadeOS's own default again does not write that default into the user's file: it removes the user's lines, so that a later update of `/etc/xdg/mimeapps.list` reaches the user:

```java title="amadeos-system · settings/ApplicationsPage.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/ApplicationsPage.java:apply"
```

An application of this book does not need any of this. It opens files and links with `DesktopLauncher` ([chapter 45](45-desktop.md#opening-links-and-files-desktoplauncher)), which calls `xdg-open`, and declares what it opens itself in the `MimeType=` line of its desktop entry ([chapter 50](50-packaging.md)): then it appears in the lists of this page.

## Date and Time: the clock and formats of their own

![The Date and Time page](images/desktop/settings-datetime.jpg)

The clock is a setting of the computer. `systemd-timedated` owns it, and `timedatectl` is its command line: `show` reads it as `Key=value` lines (`Timezone`, `CanNTP`, `NTP`, `NTPSynchronized`), `set-timezone`, `set-ntp` and `set-time` change it, and polkit asks for the administrator's password (*auth_admin_keep*, so once for a few minutes). `SystemClock` wraps the four commands behind an interface, as `SystemAccess` does with the keyring; the test hands in a fake that records the calls. The page changes the zone, then network time, then the time, because `set-time` refuses while network time is on:

```java title="amadeos-system · settings/DateTimePage.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/DateTimePage.java:clock"
```

The formats are the user's own. English menus with German dates mean one locale for texts and another for dates and numbers. POSIX has that split: `LANG` for everything, `LC_TIME`, `LC_NUMERIC`, `LC_MONETARY`, `LC_PAPER` and `LC_MEASUREMENT` for the parts. Java has it too, as `Locale.Category.DISPLAY` and `Locale.Category.FORMAT`, but it takes the format locale from `LC_CTYPE`, not from `LC_TIME`, and `AmadeApplication` sets the default locale anyway. So amade-commons keeps the region in a file of its own, `~/.config/amadeos/formats.conf`, read by [`RegionalFormats`](43-languages.md#formats-of-their-own-regionalformats): `AmadeApplication` makes it the `FORMAT` locale of every application, and for programs that are not written in Java the session and `ProcessLauncher` set the `LC_*` variables from it, leaving `LANG` alone. The page lists only regions whose glibc locale `locale -a` knows, since a missing locale would fall back to the plain C formats; the image generates all of them.

The preview below the list is formatted by Java with the chosen locale, the same code an application uses: `DateTimeFormatter.ofLocalizedDate`, `NumberFormat.getCurrencyInstance` and `WeekFields.of(locale)`. One detail: the Unicode CLDR puts a *narrow* no-break space (U+202F) before "PM" and between the thousands of French numbers, a character not every font has. The page shows it as an ordinary no-break space.

## Network: one proxy for every program

The proxy is the one setting of Settings that the applications read too. So its store is not in Settings but in amade-commons, `ProxyStore` with `proxy.conf` and the password in the keyring ([chapter 47](47-programs-json-network.md#the-proxy-of-the-desktop-network)); the Network page only edits it.

![The Proxy tab of the Network page](images/desktop/settings-proxy.jpg)

The *Proxy* tab reaches three places, each in its own way:

| Who | How the proxy gets there |
|---|---|
| The applications | They follow `proxy.conf` through `ConfigWatcher`, and change their `ProxySelector` while they run. |
| Everything started at login | `amadeos-session` turns the file into `http_proxy`, `https_proxy` and `no_proxy` with `/usr/libexec/amadeos-proxy-env`, before it starts the window manager and the panel. |
| Programs started later | `ProcessLauncher`, which the panel and the drawers use, writes the proxy as it is now into each program's environment, so a change needs no new login. |
| apt | With *Also for installing software and updates*, the package helper writes `/etc/apt/apt.conf.d/80amadeos-proxy`. |

apt runs as root, so the proxy goes through the same helper as the updates, behind polkit. A password in the proxy URL must not show in the process list, where every user can read command lines; the helper therefore reads the URLs from standard input and checks them strictly before they go into apt's configuration, because a `"` in a URL would end apt's string:

```bash title="amadeos-system · packages/packaging/root/usr/libexec/amadeos-packages"
--8<-- "amadeos-system/packages/packaging/root/usr/libexec/amadeos-packages:commands"
```

`apply()` writes the file and the keyring first and calls the helper only when the part apt sees has changed, so pressing Apply twice asks for the administrator's password once:

```java title="amadeos-system · settings/NetworkPage.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/NetworkPage.java:apply"
```

*Test* hands the settings, not yet saved, to `ProxyCheck` from amade-commons, which asks `deb.debian.org` through them; the page turns the outcome (works, password needed, password refused, HTTP error, no connection) into a translated line.

## Five languages without Guice

Settings speaks the five languages of the applications. Its texts are in `messages.properties` and its translations, with the menu letters marked by `&` ([chapter 43](43-languages.md#texts-messages)). What a tool program gets from Guice, Settings does itself in a small class: it resolves the language once, the way `CommonsModule` does for the applications, from the desktop language in `locale.conf` and then from the environment:

```java title="amadeos-system · settings/SettingsTexts.java"
--8<-- "amadeos-system/settings/src/main/java/eu/amadeos/system/settings/SettingsTexts.java:texts"
```

Everything with a name asks it: `SettingsCategory.label()` reads `category.keyboard` and `keywords()` `category.keyboard.keywords`, the pages their labels, the status line `status.applied` with the control's name as its argument. Two details show where texts hide. The scaling modes of the backdrop are an enum in `base`, whose `toString` the combo box used to show; a renderer now shows `backdrop.scale.fill` and its translations instead, and `base` stays free of the texts of Settings. And the status lines are built from parts (`Bildschirm: Schoner nach 10 Min., Sperre aus`), so each part is a text of its own with `{0}` for the number, never English glued to a translation.

`SettingsTextsTest` runs `TranslationCheck` over the five files and checks a German and a French line. `SettingsWindowTest` compares English texts, so it sets the language with `SettingsTexts.use(Locale.ENGLISH)` before it starts: a test must not depend on the language of the computer it runs on.

## Exercises

1. **Following the language switch.** Settings reads the language at start. Let it follow the panel's language button while it is open: `LocaleStore` can watch `locale.conf`. Which texts are already on the screen, and how do you replace them?
2. **Resuming the session.** Let the Startup page offer CDE's *Resume current session*: at logout, record the programs whose windows are open (`WM_COMMAND`, or the desktop entry of their `WM_CLASS`), and at the next login start them again from `amadeos-session autostart`. Which programs cannot be resumed that way, and what should the page say about them?
3. **One monitor at a time.** With two monitors a maximized window covers both. Let the window manager ask RandR for the monitors (`XRRGetMonitors`, or `xrandr --listmonitors` at each root `ConfigureNotify`) and maximize a window on the monitor that holds its centre. Where should the Front Panel go, and what does `_NET_WORKAREA` have to say then?
4. **Fixed addresses.** Add a *Settings…* button to the wired connection of the Network page: IPv4 automatic or manual, address with prefix, gateway and DNS, written with `nmcli connection modify <name> ipv4.method manual ipv4.addresses … ipv4.gateway … ipv4.dns …`. How do you test the command without NetworkManager, and what has to happen to the active connection afterwards?
5. **A picture for each user.** Let *Add User…* and the details offer a picture, kept as `/var/lib/AccountsService/icons/<login>` like other desktops, and let the login greeter show a list of users with their pictures. Which part runs as root, and how does the greeter read the pictures before anyone is logged in?
6. **Moving a window to another workspace.** Add shortcuts *Move the window to workspace 1* to *4* (Super+Shift+1 to 4): a new `ShortcutAction` with its texts, and in the window manager the window's `_NET_WM_DESKTOP` changed and the window unmapped. What should happen to the focus?
7. **A theme editor.** Add *New…* to the Color page: pick a base colour, derive the rest with `DesktopTheme.fromBase`, show the palette and write `~/.config/amadeos/themes/<id>/theme.properties`.

## Summary

- Settings is a desktop module: it starts without Guice and runs the X server's own tools.
- One set of pages serves two views, the sidebar with a search and CDE's row of buttons; the controls are an enum with groups and translated keywords.
- It writes `theme.conf` through `ThemeManager`, atomically, because a dozen programs read the file within milliseconds of a change.
- The window manager and the panel also follow the root window property `_AMADEOS_THEME`; the applications follow the file alone.
- Accounts and groups change through a root helper behind polkit that holds the rules itself; the window only reads `/etc/passwd` and `/etc/group`.
- The text size travels with the theme in `font.conf`; the window settings are a record in `base` that the window manager follows through `window.conf`, and the panel follows `panel.conf` and `workspaces.conf` the same way.
- Startup switches off a script of the system in a file of the user's, `startup.conf`, and keeps the user's programs as desktop entries in `~/.config/autostart`.
- The System pages get the keyring, the package manager and the time zone as one record, so tests hand in stand-ins; the keyring is unlocked through GNOME Keyring's own interface, in Settings' own dialog.
- *Sound*, *Bluetooth* and *Printers* act at once and have no *Apply*; their backends are interfaces in `SystemAccess`, over `pactl`, BlueZ on D-Bus with an agent of their own, and CUPS with `lpadmin -m everywhere`.
- The Network page edits the proxy that amade-commons keeps for every program; the session exports it at login, the launcher at every start, and the package helper writes apt's copy from standard input.
- Settings of the X server are files first and commands second, so the session can apply them again at every login.
- Desktop shortcuts are data: an enum of actions, a file of differences, and grabs the window manager takes anew when the file changes; a dialog reads grabbed keys through an active keyboard grab on its own X connection.
- Accessibility uses what X already has: AccessX through `xkbset`, the pointer through Xcursor resources, high contrast as a palette.
- GTK and Java programs follow the desktop through XSETTINGS: Settings writes the configuration of `xsettingsd` and signals it, so running programs change at once.
- The Display page sets all monitors in one `xrandr` call, saves only a layout the user kept within 15 seconds, one per set of monitors; the window manager and the panel follow the new root size themselves.
- Scale on X11 is a whole factor (Java's `uiScale`, GTK's window scale, frames drawn through a scaled `Graphics2D`) plus a font resolution (`Xft.dpi`) for the rest.
- Without Guice, a small class resolves the language from `locale.conf` and loads the texts; status lines are built from translated parts.
