# Mobile Apps for Android and iOS

amadeOS has no apps for phones, and this book does not build one. But many developers who write desktop programs also write a phone app now and then, often as the mobile side of a web service, and amadeOS is a good place to do it. This appendix sets up the tools: the Android SDK, the emulator with hardware acceleration, a real phone over USB, and the two cross-platform stacks most small teams use today.

- **Flutter**: one code base in Dart, drawn by Flutter's own engine, for Android, iOS and the web.
- **Ionic + Capacitor + Angular**: a web app in TypeScript, which Capacitor wraps into a native Android and iOS app and connects to the camera, files and other phone features through plugins.

Neither stack uses amade-commons or Swing. What carries over from the rest of the book is the way of working: a terminal, Git, VS Code or another editor, and a build you can run without an IDE.

## What you need

| Tool | Why | Version |
|---|---|---|
| **JDK** | runs Gradle, which builds the Android part of both stacks | 25, the same as for the rest of this book; Android Studio brings its own |
| **Android SDK** | compiler platforms, `adb`, the emulator and its system images | the *command-line tools*, or Android Studio, which installs them |
| **Flutter SDK** | Stack 1 | current stable, 3.50 at the time of writing |
| **Node.js + npm** | Stack 2: Angular, the Ionic CLI, the Capacitor CLI | 24 or newer (Capacitor 9's minimum), the current LTS is best |
| **VS Code** | the editor; chapter 0 installs it | any recent |
| **A Mac with Xcode** | only for iOS | see [iOS](#ios-needs-a-mac) |

## Command line or Android Studio?

You can build Android apps with only the command-line tools and an editor, or install **Android Studio**, Google's IDE. Both use the same SDK folder (`~/Android/Sdk`), so you can start with one and add the other later.

| | Command line + VS Code | Android Studio |
|---|---|---|
| Download | about 150 MB, plus the SDK parts you choose | about 1.6 GB, plus the SDK |
| SDK and emulators | `android sdk`, `android emulator` | *SDK Manager* and *Device Manager*, with a wizard on first start |
| JDK | the JDK 25 from chapter 0 | its own, inside the installation |
| Good for | Flutter and Ionic work, where nearly all code is Dart or TypeScript; scripts and CI, which use exactly these commands | native Java or Kotlin code in a plugin, Logcat with filters, the layout inspector, the profiler, signing wizards |
| Memory | VS Code plus Gradle | Android Studio alone wants 8 GB of RAM, 16 GB is comfortable |

**Recommendation:** start with the command line and VS Code. For Flutter and Ionic, Android Studio is only the place where the SDK comes from; the daily commands (`flutter run`, `npx cap run android`) are the same either way, and VS Code is the editor you already use for the rest of this book. The command-line setup is also what a build server does, so nothing works only on your machine. Install Android Studio as well when you write native code (a Capacitor plugin, a Flutter platform channel), when a Gradle error needs the IDE's help, or when you want its profiler and Logcat window. If you are new to Android and want the fewest manual steps, Android Studio's first-start wizard is the easier way in: it installs the SDK, a JDK and an emulator in one go.

## The Android SDK from the command line

Download the **Command line tools only** archive for your system from the bottom of [developer.android.com/studio](https://developer.android.com/studio#command-line-tools-only), then:

=== "amadeOS, Debian, Ubuntu"

    ```bash
    sudo apt install openjdk-25-jdk unzip   # the JDK is already there after chapter 0
    mkdir -p ~/Android/Sdk/cmdline-tools && cd ~/Android/Sdk/cmdline-tools
    unzip ~/Downloads/commandlinetools-linux-*_latest.zip   # creates a folder cmdline-tools
    mv cmdline-tools latest
    ```

    Add to `~/.bashrc` and open a new terminal:

    ```bash
    export ANDROID_HOME="$HOME/Android/Sdk"
    export PATH="$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator"
    ```

=== "Windows"

    Use the **Temurin 25** from chapter 0 (or `winget install EclipseAdoptium.Temurin.25.JDK`). Extract the zip so that its `bin` folder ends up at `%LOCALAPPDATA%\Android\Sdk\cmdline-tools\latest\bin`. Set the user environment variable `ANDROID_HOME` to `%LOCALAPPDATA%\Android\Sdk` and add `%ANDROID_HOME%\cmdline-tools\latest\bin`, `%ANDROID_HOME%\platform-tools` and `%ANDROID_HOME%\emulator` to the user `PATH` (*Settings → System → About → Advanced system settings → Environment Variables*). Open a new terminal; the commands below are the same.

=== "macOS"

    ```bash
    brew install --cask temurin@25        # already there after chapter 0
    mkdir -p ~/Library/Android/sdk/cmdline-tools && cd ~/Library/Android/sdk/cmdline-tools
    unzip ~/Downloads/commandlinetools-mac-*_latest.zip && mv cmdline-tools latest
    ```

    Add to `~/.zshrc`:

    ```bash
    export ANDROID_HOME="$HOME/Library/Android/sdk"
    export PATH="$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator"
    ```

The archive contains the **Android CLI**, one command `android` for the whole SDK. Install the parts you need with it. The last package is the system image for the emulator; on an ARM computer (an Apple Silicon Mac) write `arm64-v8a` instead of `x86_64`:

```bash
android sdk install platform-tools emulator platforms/android-37 \
  system-images/android-37/google_apis/x86_64
android sdk list                    # what is installed; android sdk list --all shows everything available
adb version
```

Android 17 is API level 37, which Capacitor 9 compiles against. Packages are named as paths with slashes (`platforms/android-37`, `build-tools/37.0.0`); the old names with semicolons (`platforms;android-37`) are still understood. Gradle downloads further parts (the build tools, an older platform a Flutter project asks for, an NDK) by itself during the first build. `android sdk update` brings everything up to date later. If `android` picks another SDK folder than `ANDROID_HOME`, give it the folder with `android --sdk="$ANDROID_HOME" sdk ...`.

!!! warning "Pitfall: the `latest` folder"
    The tools must sit in `cmdline-tools/latest/bin`, not in `cmdline-tools/bin` and not in `cmdline-tools/latest/cmdline-tools/bin`. With any other layout the tools cannot find the SDK root, and `flutter doctor` reports *cmdline-tools component is missing*. `ANDROID_HOME` points to the SDK root (`~/Android/Sdk`), never to the tools folder.

!!! warning "Pitfall: the JDK and Gradle"
    Each Android project fixes its Gradle version in `android/gradle/wrapper/gradle-wrapper.properties`, and Gradle can only run on JDKs it knows. This appendix uses **JDK 25** throughout, which needs **Gradle 9.1 or newer**: Capacitor 9 projects come with Gradle 9.8 and the Android Gradle Plugin 9.4, and current Flutter projects with Gradle 9 as well. An older project (Capacitor 8 used Gradle 8.14) stops with *Unsupported class file major version 69*. Do not install an old JDK for it; update its Gradle wrapper instead: for Capacitor with `npx cap migrate` (see [Upgrading from Capacitor 8](#upgrading-from-capacitor-8)), otherwise by setting a newer version in `distributionUrl` of `gradle-wrapper.properties`.

!!! info "Behind the scenes: `sdkmanager` and `avdmanager`"
    Older guides, and the CONTRIBUTING files of many projects, install the SDK with `sdkmanager` and create emulators with `avdmanager`. Both still come with the command-line tools, but Google has marked them as deprecated: `sdkmanager` now prints a warning and hands the work to the [Android CLI](https://developer.android.com/tools/agents/android-cli), and `sdkmanager --licenses` is no longer needed. Translate such instructions: `sdkmanager --install "platforms;android-37"` becomes `android sdk install platforms/android-37`, `avdmanager create avd` becomes `android emulator create`. The Android CLI was written with AI coding agents and CI in mind as well; `android init` installs its agent skills, which you only need if an agent such as Claude Code drives the Android tools for you.

## Android Studio instead

=== "amadeOS, Debian, Ubuntu"

    The simplest way is the **JetBrains Toolbox** from chapter 0: it lists Android Studio next to IntelliJ IDEA, installs it and keeps it up to date. Without the Toolbox, download the Linux `.tar.gz` from [developer.android.com/studio](https://developer.android.com/studio), unpack it to `~/android-studio` and start `~/android-studio/bin/studio.sh`. Install the **32-bit libraries** Android Studio's tools still need (see Google's [install page](https://developer.android.com/studio/install)).

=== "Windows"

    ```powershell
    winget install Google.AndroidStudio
    ```

=== "macOS"

    ```bash
    brew install --cask android-studio
    ```

On the first start the setup wizard installs the SDK into `~/Android/Sdk` (Windows: `%LOCALAPPDATA%\Android\Sdk`, macOS: `~/Library/Android/sdk`) and offers to create an emulator. Then open *More Actions → SDK Manager → SDK Tools* and also tick **Android SDK Command-line Tools (latest)**: Flutter needs them, and so do the commands in the rest of this appendix. Set `ANDROID_HOME` and the `PATH` as shown above, so that the terminal finds the same SDK as the IDE. Capacitor 9 projects need Android Studio 2026.1.4 or newer.

## The emulator and KVM

The Android emulator is a virtual machine. Without hardware acceleration it is too slow to use; on Linux the acceleration is **KVM**, a part of the kernel that amadeOS already has. The emulator brings its own QEMU, so no `qemu-kvm` or libvirt package is needed.

```bash
grep -cE 'vmx|svm' /proc/cpuinfo     # more than 0: the processor can virtualise
ls -l /dev/kvm                       # crw-rw-rw- or group kvm
emulator -accel-check                # "KVM ... is installed and usable."
```

If `grep` prints 0, switch on *Intel VT-x* or *AMD-V / SVM* in the firmware setup (BIOS/UEFI). If `/dev/kvm` exists but your user may not open it, add yourself to the group and log out and in again:

```bash
sudo usermod -aG kvm "$USER"
```

Then create a virtual phone (an *AVD*) and start it. `android emulator create` builds it from a hardware profile:

```bash
android emulator create --list-profiles             # medium_phone, large_desktop, ...
android emulator create medium_phone                # without a profile: medium_phone
android emulator list                               # the name of the new device
android emulator start <name>                       # returns when Android has booted
adb devices                                         # emulator-5554   device
android emulator stop <name>
```

`android emulator start` is the comfortable way. The emulator program itself is still there and takes the options of the next boxes: `emulator -list-avds` shows the same names, `emulator -avd <name>` starts one.

Inside the emulator, `localhost` is the phone itself. A server running on your computer, for example the backend of your app on port 8080, is at **`http://10.0.2.2:8080/`**.

!!! warning "Pitfall: a black or crashing emulator window"
    The emulator draws with the graphics card by default. On laptops with two GPUs or with the nouveau driver this can give a black window or a crash at start. Start it with software rendering instead: `emulator -avd <name> -gpu swiftshader_indirect`. It costs a little speed, nothing else.

!!! tip "Tip: typing on the computer keyboard"
    If keys typed on the computer do not reach the emulator, set `hw.keyboard=yes` in `~/.android/avd/<name>.avd/config.ini` and restart it.

!!! info "Behind the scenes: amadeOS inside QEMU"
    If amadeOS itself runs in a virtual machine (for example with the `run-qemu.sh` script of the amadeos repository), the emulator needs *nested* virtualisation: the host must pass the processor through (`-cpu host`) and allow nesting (`cat /sys/module/kvm_intel/parameters/nested` prints `Y`, or `kvm_amd` on AMD). A real phone over USB is often the simpler choice there.

## A real phone over USB

1. On the phone, open *Settings → About phone* and tap *Build number* seven times. *Developer options* appear under *System*.
2. In *Developer options*, switch on **USB debugging**.
3. Connect the phone, unlock it and accept the prompt *Allow USB debugging?* for this computer.

```bash
adb devices
List of devices attached
R58N12ABCDE     device
```

`unauthorized` means the prompt was not accepted: unplug, *Revoke USB debugging authorisations* in the developer options, plug in again. `no permissions` means Linux does not let your user open the device; install the udev rules for Android devices and plug in again:

```bash
sudo apt install android-sdk-platform-tools-common
```

The most useful `adb` commands:

| Command | What it does |
|---|---|
| `adb install -r app-debug.apk` | installs or updates an app (`adb uninstall <package>` removes it, with its data) |
| `adb logcat` | the phone's log; `adb logcat --pid=$(adb shell pidof -s <package>)` shows only your app |
| `adb reverse tcp:8080 tcp:8080` | the phone's `localhost:8080` reaches port 8080 on your computer, through the cable, in any Wi-Fi |
| `adb shell` | a shell on the phone |
| `adb pair <ip>:<port>` and `adb connect <ip>:<port>` | *Wireless debugging* (Android 11+), after the developer options show the address and pairing code |

With several phones or emulators connected, choose one with `export ANDROID_SERIAL=<serial>` or `adb -s <serial> ...`.

!!! tip "Tip: a local backend over the cable"
    During development the app often talks to a server on your computer. Instead of sharing that server in the Wi-Fi, which needs the same network, an open firewall port and a network that does not isolate its devices from each other, use `adb reverse` and enter `http://localhost:8080/` in the app. The server can listen on `127.0.0.1` only, and the connection works in any network. Repeat `adb reverse` after reconnecting the cable.

## Stack 1: Flutter

Flutter apps are written in Dart. Flutter draws every pixel itself, so an app looks the same on Android and iOS, and *hot reload* shows a change in the running app within a second.

=== "amadeOS, Debian, Ubuntu"

    ```bash
    sudo apt install curl git unzip xz-utils zip libglu1-mesa
    ```

    Then either let VS Code do the rest: install the **Flutter** extension (`code --install-extension Dart-Code.flutter`), open the command palette and run *Flutter: New Project*; it offers to download the SDK and to add it to the `PATH`. Or install it by hand: download the stable `.tar.xz` from the [Flutter SDK archive](https://docs.flutter.dev/install/archive) and

    ```bash
    mkdir -p ~/develop
    tar -xf ~/Downloads/flutter_linux_*-stable.tar.xz -C ~/develop/
    echo 'export PATH="$HOME/develop/flutter/bin:$PATH"' >> ~/.bashrc
    ```

=== "Windows"

    Install the Flutter extension in VS Code and let it download the SDK, or extract the zip from the [Flutter SDK archive](https://docs.flutter.dev/install/archive) to a path without spaces (for example `C:\dev\flutter`) and add `C:\dev\flutter\bin` to the user `PATH`.

=== "macOS"

    ```bash
    brew install --cask flutter
    ```

Open a new terminal, connect Flutter to the SDK and the JDK, and let it check everything:

```bash
flutter config --android-sdk "$ANDROID_HOME"
flutter config --jdk-dir /usr/lib/jvm/java-25-openjdk-amd64   # or leave out with Android Studio
flutter doctor --android-licenses         # accept if asked; newer SDKs need no licence step
flutter doctor
```

For Android development only the line **Android toolchain** must be green. Complaints about Chrome, Android Studio or the Linux desktop toolchain (clang, GTK) can be ignored, as long as you do not build for those targets.

A first app, on the running emulator:

```bash
flutter create --org eu.example hello_flutter
cd hello_flutter
flutter emulators                         # the AVDs; flutter emulators --launch <name> starts one
flutter devices                           # emulator-5554, your phone, linux, chrome ...
flutter run -d emulator-5554
```

In the terminal of `flutter run`, `r` reloads the changed code into the running app, `R` restarts it, `q` quits. In VS Code, *Run → Start Debugging* (F5) does the same with breakpoints; the device is chosen in the status bar.

| Task | Command |
|---|---|
| Debug APK to pass around | `flutter build apk --debug` → `build/app/outputs/flutter-apk/app-debug.apk` |
| Release bundle for the Play Store | `flutter build appbundle` (needs a signing key) |
| A setting fixed at build time | `flutter run --dart-define=API_BASE_URL=http://10.0.2.2:8080/`, read in Dart with `String.fromEnvironment('API_BASE_URL')` |
| Tests | `flutter test` |

!!! warning "Pitfall: HTTP in release builds"
    Android release builds refuse plain `http://` connections. A local test server without TLS therefore only works with a **debug** build (or with an explicit network security configuration). Use HTTPS for everything that leaves your desk.

## Stack 2: Ionic + Capacitor + Angular

Here the app is a web application: Angular for the structure, Ionic's components for the look of a phone app, and **Capacitor** to put the built web app into a native Android and iOS project. Capacitor plugins give the JavaScript access to the camera, the file system, a SQLite database, a barcode scanner and the like. The native projects (`android/`, `ios/`) are ordinary Gradle and Xcode projects, kept in Git next to the web code.

**Node.js** first. The `nodejs` package of Debian 13, and so of amadeOS, is version 20, too old for current Angular and Capacitor. Install Node with **nvm**, which keeps it in your home folder and switches versions per project:

=== "amadeOS, Debian, Ubuntu"

    ```bash
    curl -o- https://raw.githubusercontent.com/nvm-sh/nvm/v0.41.0/install.sh | bash
    # open a new terminal
    nvm install --lts
    node --version && npm --version
    ```

=== "Windows"

    Install the current LTS from [nodejs.org](https://nodejs.org/en/download) (`.msi`), or [nvm-windows](https://github.com/coreybutler/nvm-windows) for several versions (`nvm install lts`, then `nvm use lts`).

=== "macOS"

    ```bash
    brew install node      # or nvm, as on Linux
    ```

This appendix uses **Capacitor 9**, which needs Node 24 or newer, compiles for Android 17 (API 37, minimum API 26) and builds with Gradle 9.8 on JDK 25.

Then the Ionic CLI and a first app:

```bash
npm install -g @ionic/cli
ionic start hello-ionic tabs --type=angular --capacitor
cd hello-ionic
ionic serve                     # in the browser, with live reload: most work happens here
```

Add Android, build the web part and copy it into the native project:

```bash
npx cap add android             # once; creates android/
npm run build                   # Angular build into www/ or dist/.../browser (see webDir in capacitor.config.ts)
npx cap sync android            # copies the web build and the plugins into android/
```

Run it, entirely from the terminal:

```bash
npx cap run android --list                 # the devices and emulators
npx cap run android --target emulator-5554
ionic cap run android -l --external        # with live reload from your computer
```

Or build the APK with Gradle directly, the way a build server does:

```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`npx cap open android` opens the project in Android Studio instead. On Linux, Capacitor looks for it at `/usr/local/android-studio/bin/studio.sh`; if yours is elsewhere, tell it with `export CAPACITOR_ANDROID_STUDIO_PATH="$HOME/android-studio/bin/studio.sh"`. With the Toolbox, use the path of the launcher script the Toolbox shows in its settings.

### Upgrading from Capacitor 8

A project still on Capacitor 8 (Gradle 8.14, Android API 36) moves to Capacitor 9 with these commands; `migrate` updates the dependencies, the Gradle wrapper, the Android Gradle Plugin and the SDK levels:

```bash
npm i -D @capacitor/cli@latest
npx cap migrate
npm run build && npx cap sync
```

Check the result with `git diff` and the [Capacitor 9 update guide](https://capacitorjs.com/docs/updating/9-0), which lists the few manual steps. Community plugins need versions made for Capacitor 9.

### The daily cycle

The cycle to remember: **change web code → `npm run build` → `npx cap sync` → run.** Forgetting `sync` is the most common reason why the phone still shows the old version. After adding a Capacitor plugin with `npm install`, `npx cap sync` is needed too, because it copies the plugin's native code into `android/`.

!!! tip "Tip: debugging the WebView"
    The app runs in Android's WebView, which the developer tools of a Chromium-based browser can inspect: open `chrome://inspect` in Chromium on amadeOS (`sudo apt install chromium`), and the app on the emulator or the USB phone appears under *Remote Target*, with console, network and DOM.

!!! warning "Pitfall: CORS in the browser, not on the phone"
    Many public web services send no CORS headers, so their answers are blocked under `ionic serve`. On the phone the same request works if it goes through the native HTTP stack: switch it on in `capacitor.config.ts` with `plugins: { CapacitorHttp: { enabled: true } }`. Do not take a failure in the browser as a failure of the service.

In VS Code, the extensions **Angular Language Service** (`Angular.ng-template`) and **Ionic** (`ionic.ionic`, which runs, syncs and debugs on devices from the sidebar) are all you need.

## Which stack?

| | Flutter | Ionic + Capacitor + Angular |
|---|---|---|
| Language | Dart | TypeScript, HTML, CSS |
| Drawing | Flutter's own engine, the same on every phone | the phone's WebView, styled by Ionic like the platform |
| Good when | the app is mostly its own interface, with animations; the team learns one new language | the team already writes Angular or web code; the app also runs as a website; existing web code is reused |
| Hot reload | in the running app on phone or emulator | in the browser with `ionic serve`, on the phone with `-l` |
| Native code | platform channels in Kotlin/Swift | Capacitor plugins in Java/Kotlin/Swift |

Both reach the same phone features through plugins, and both need the same Android SDK, emulator and `adb`. Choose by what the team already knows.

## iOS needs a Mac

Apple's tools run only on macOS. Neither stack can build, sign or start an iOS app on amadeOS, and there is no iPhone simulator for Linux. What works is a division of labour: write and test the shared code on amadeOS with Android and the browser, push it with Git, and build the iOS app on a Mac.

On the Mac: **Xcode** from the App Store, then `sudo xcodebuild -runFirstLaunch`. Flutter: `flutter run` on the iOS simulator, plus CocoaPods (`brew install cocoapods`) for plugins that still need it. Capacitor 9 uses only the Swift Package Manager for iOS, no CocoaPods: `npx cap add ios`, `npx cap sync ios`, `npx cap open ios`. Installing on a real iPhone needs an Apple ID in Xcode, a paid Apple developer account for distribution. A hosted macOS build machine (for example a macOS runner on GitHub Actions) can build the iOS app without a Mac on your desk, but signing still needs Apple's certificates.

## When something goes wrong

| Symptom | Cause and remedy |
|---|---|
| `android sdk`: no SDK found; `flutter doctor`: *cmdline-tools component is missing* | the tools are not in `cmdline-tools/latest/bin`, or `ANDROID_HOME` points to the wrong folder; see [the `latest` folder](#the-android-sdk-from-the-command-line) |
| *Unsupported class file major version 69* | an older project's Gradle (below 9.1) runs on Java 25; update its Gradle wrapper (`npx cap migrate` for Capacitor 8 projects) |
| `emulator`: */dev/kvm permission denied* or *KVM is not installed* | `sudo usermod -aG kvm $USER` and log in again; virtualisation switched on in the firmware |
| emulator window black, or it closes at once | `-gpu swiftshader_indirect` |
| `adb devices`: `unauthorized` or `no permissions` | accept the prompt on the phone; install `android-sdk-platform-tools-common` and reconnect |
| app on the emulator cannot reach `localhost:8080` | inside the emulator, the computer is `10.0.2.2`; on a USB phone use `adb reverse` |
| `npm install`: *EBADENGINE* or *Unsupported engine* | Node is too old; `nvm install --lts` |
| the phone shows the old version of an Ionic app | `npm run build && npx cap sync` before running |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | the installed app was signed with another key (another computer's debug key); `adb uninstall <package>` first, which deletes its data |
