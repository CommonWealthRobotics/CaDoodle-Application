# CaDoodle on Pixel and an external monitor

## Open CaDoodle again

1. Connect the external monitor in Android **Desktop** mode. Open **Terminal** from the monitor's Android desktop. If Terminal is already open on the phone, move that window to the monitor. [Android desktop windowing and connected displays](https://support.google.com/android/answer/16928875)
2. At the Debian prompt, run `DISPLAY=:0 /opt/cadoodle/bin/CaDoodle`. Tap or click Terminal's monitor icon to open the Linux desktop. If the editor is already running, go straight to the monitor icon.
3. In **Terminal → More options → Settings → Advanced → Display resolution**, choose **Full**. Maximize the Android Terminal window, then resize the CaDoodle window inside it if the toolbar or shape palette is clipped. Use Terminal's keyboard icon to hide the on-screen keyboard when using the monitor.

## Result on December 5, 2026

**Confirmed on this Pixel 10 Pro XL.** The Windows download matches the publisher's ARM64 Debian asset by SHA-256. The Pixel's Debian guest reports package 1.9.015 installed, and the bundled editor identifies itself as 0.46.154. JavaFX initialized its X11 ES2 pipeline using Mesa Zink over Vulkan on the Pixel's PowerVR GPU.

I created the `Fruitful_Hoverbike` test project, placed a red solid cube, switched the camera to Top view, then reopened the project from Project Manager and confirmed the cube persisted. The guest recorded autosave and a 1,630-byte `.doodle` file. After moving Terminal to the 1920 × 1080 external display and widening the editor, I exported the cube as a Fast STL and verified that the binary contains 12 triangles with 20 × 20 × 20 mm extents. The editor was left open on the external monitor with the test project visible. Basic interaction used ADB-injected input. Physical touch and mouse ergonomics were outside this check.

Wireless ADB connected to a Pixel 10 Pro XL running Android 17 build `CP4A.261105.040.A1`. The 842,635,830-byte transfer completed and the copy in Android Downloads matched the publisher's SHA-256. I enabled the Linux development environment, granted Terminal's required Nearby devices permission, and initiated the roughly 607 MB Debian image download. Terminal reached a shell running Debian 13.7 on `arm64` and exposed the package at `/mnt/shared/Download/CaDoodle-Linux-arm64.deb`.

| Package detail | Observed value |
| --- | --- |
| File | `C:\Users\dalex\Downloads\CaDoodle-Linux-arm64.deb` |
| Package and version | `cadoodle` 1.9.015 |
| Architecture | Debian `arm64`; launcher and sampled runtime binaries are AArch64 ELF |
| Download size | 842,635,830 bytes |
| Declared installed size | 1,042,456 KiB, about 1 GiB before additional dependencies and projects |
| Declared dependencies | `libc6 (>= 2.17)`, `libgcc-s1`, `libstdc++6` |
| Java and desktop | Bundles Java 25.0.4.1 and JavaFX native libraries including GTK3 and Prism ES2 |
| Launcher | `/opt/cadoodle/bin/CaDoodle` |
| SHA-256 | `cf6ababedcd1ace9ed5aa49f03ac9efddac87ed31e41adcf6c973ac1e2871953` |

The launcher requests the glibc loader `/lib/ld-linux-aarch64.so.1`. The post-install script calls `xdg-desktop-menu`, which is supplied by `xdg-utils` and missing from the declared dependency list. Static inspection also found a JavaFX GTK3 dependency on `libXtst.so.6` and a Prism ES2 dependency on X11, XFree86-VidMode, and OpenGL libraries. [Publisher's 1.9.015 assets](https://github.com/CommonWealthRobotics/CaDoodle/releases/expanded_assets/1.9.015)

## 1. Confirm the Pixel and stage the package

Use either Wireless debugging with a paired workstation on the same network, or connect the unlocked phone with a data-capable USB cable and authorize USB debugging. Use the SDK's ADB in PowerShell. Set `$serial` to the physical Pixel's serial or wireless transport name from the output. [Android wireless ADB setup](https://developer.android.com/tools/adb#wireless)

```powershell
$adb = 'C:\Users\dalex\AppData\Local\Android\Sdk\platform-tools\adb.exe'
$deb = 'C:\Users\dalex\Downloads\CaDoodle-Linux-arm64.deb'
& $adb devices -l
$serial = Read-Host 'Physical Pixel serial or wireless transport from adb devices'
& $adb -s $serial shell getprop ro.product.model
& $adb -s $serial shell getprop ro.product.cpu.abilist
& $adb -s $serial shell getprop ro.build.fingerprint
& $adb -s $serial shell df -h /sdcard/Download
```

Continue once the model identifies the Pixel and the ABI list includes `arm64-v8a`. If the destination already exists, check its hash and reuse it if it matches. With sufficient free storage, transfer and verify the package.

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath $deb
& $adb -s $serial push $deb '/sdcard/Download/CaDoodle-Linux-arm64.deb'
& $adb -s $serial shell sha256sum /sdcard/Download/CaDoodle-Linux-arm64.deb
```

## 2. Open the Pixel's Debian guest

On the Pixel, go to **Settings → System → Developer options → Linux development environment**. Enable it, open **Terminal**, and allow the initial Debian download if prompted. In Terminal, check the guest release, architecture, and storage. The guest should report `arm64`. Leave room for about 1 GiB of installed files, additional dependencies, and test projects. [Android Linux Terminal setup](https://developer.android.com/about/versions/15/release-notes) · [Android Virtualization Framework](https://source.android.com/docs/core/virtualization/usecases)

```bash
cat /etc/os-release
dpkg --print-architecture
df -h "$HOME" /opt
find /mnt/shared -maxdepth 2 -name CaDoodle-Linux-arm64.deb -print
```

Depending on the Terminal build, Android's Download directory may appear at `/mnt/shared` or `/mnt/shared/Download`. Use the path printed above. If the guest cannot see it, check Terminal's shared-storage access and confirm that Android Files shows the staged copy. [Android Download sharing](https://www.androidauthority.com/access-android-files-from-linux-terminal-3536713/)

## 3. Install in Debian

Replace the path below if the guest reports a different shared location. Check the file hash and package metadata before installing. The bundled Java runtime is already part of the package.

```bash
deb=/mnt/shared/Download/CaDoodle-Linux-arm64.deb
sha256sum "$deb"
dpkg-deb -f "$deb" Package Version Architecture Depends
sudo apt-get update
sudo apt-get install xdg-utils libgtk-3-0t64 libxtst6 libx11-6 libxxf86vm1 libgl1 libgl1-mesa-dri
sudo install -d /usr/share/applications /usr/share/desktop-directories /etc/xdg/menus/applications-merged
sudo apt-get install "$deb"
dpkg-query -W -f='${Status} ${Version} ${Architecture}\n' cadoodle
```

The tested guest is Debian 13.7, which uses `libgtk-3-0t64`. Check `apt-cache policy libgtk-3-0 libgtk-3-0t64` on another release to identify its package name. If APT cannot read the shared file, copy it into the guest home directory, check its hash again, and install using that absolute path.

On the first attempt, the package unpacked but its post-install script returned `No writable system menu directory found`. After creating the three directories above, `sudo dpkg --configure cadoodle` completed. The package then reported `install ok installed 1.9.015 arm64`. Creating the directories before APT runs avoids that step on a fresh guest.

## 4. Launch and verify CAD

On this Pixel build, Weston and an X11 socket at `/tmp/.X11-unix/X0` were already available. Run the command below from the normal Debian shell, then tap Terminal's monitor icon to see the app. At the first-run Auto-Updater, choose **Use OS Only (No Internet)** and tap **Use LTS**. That extracted the application and its bundled JVM into `~/bin/CaDoodle-ApplicationInstall`, so leave additional free guest storage for those files.

For subsequent sessions, open Android **Terminal**, enter `DISPLAY=:0 /opt/cadoodle/bin/CaDoodle`, and tap the monitor icon. The same foreground command reopened the editor after leaving and returning to Terminal. Landscape made the Basic Shapes panel reachable on the phone. I used temporary landscape rotation for the check and restored the original auto-rotate setting afterward.

```bash
DISPLAY=:0 /opt/cadoodle/bin/CaDoodle 2>&1 | tee "$HOME/cadoodle-launch.log"
# In Bash, read the launcher's exit status immediately after CaDoodle exits.
echo "${PIPESTATUS[0]}"
```

If a different Terminal build has a display error, check the X11 socket and Weston/XWayland first. If a build requires manual compositor startup, use its graphical shell and start `weston --xwayland` with the `xwayland` package installed. JavaFX software rendering can help diagnose a 2D startup failure, but the 3D CAD editor needs a working accelerated Prism pipeline. [Pixel graphical Terminal walkthrough](https://www.androidauthority.com/run-desktop-linux-apps-on-android-how-to-3586539/)

```bash
JAVA_TOOL_OPTIONS="-Dprism.order=sw -Dprism.verbose=true" \
  /opt/cadoodle/bin/CaDoodle 2>&1 | tee "$HOME/cadoodle-software.log"
```

If the loader reports a missing library, check `ldd` on the file named in the error. For a GTK or Prism error, inspect `/opt/cadoodle/lib/runtime/lib/libglassgtk3.so` or `/opt/cadoodle/lib/runtime/lib/libprism_es2.so`. If the loader reports an unsupported glibc symbol, record the exact binary and guest version. The publisher also provides a separate ARM64 Bookworm package, which would be a separate compatibility test. [CaDoodle release assets](https://github.com/CommonWealthRobotics/CaDoodle/releases/expanded_assets/1.9.015)

The guest also has `x11-utils`, `x11-xserver-utils`, and `xdotool` from display diagnostics during this test. CaDoodle was already running before those tools were installed. The phone's Downloads contains the installer and the CaDoodle test logs used to collect the evidence below.

## 5. Move a running session to the monitor

The Pixel had a connected `V156F1` monitor running in extended desktop mode at 1920 × 1080. I moved the existing Android Terminal task, which already contained the running Linux session and editor. To repeat the same ADB procedure from PowerShell, reuse the `$adb` and `$serial` values from step 1. Use this procedure when Terminal is on the phone and has its own root task. If the root contains other windows, use Android's window controls to move Terminal individually.

```powershell
& $adb -s $serial shell am stack list
& $adb -s $serial shell dumpsys display
$terminalTask = Read-Host 'RootTask ID containing only the Terminal task'
$monitorDisplay = Read-Host 'Logical display ID for the external monitor'
& $adb -s $serial shell am display move-stack $terminalTask $monitorDisplay
& $adb -s $serial shell am stack list | Select-String -Pattern 'virtualization.terminal' -Context 2,0
```

In this session, Terminal's task ID was `17604`, and the external monitor's logical display ID was `7`. These IDs can change when Android restarts or the display reconnects. For screenshot evidence, `dumpsys SurfaceFlinger --display-id` reports a separate physical ID. The physical ID on this monitor was `4639601891589404417`.

Terminal's **Half** resolution enlarged the Linux desktop enough to clip controls even on the monitor. I switched it to **Full** and verified that the Debian display reported 1920 × 1035 inside the 1920 × 1080 monitor, with the remaining space used by Android. I left Terminal maximized and resized CaDoodle to 1840 × 910. If the Linux window needs resizing again, drag its edges or use this from a second Debian shell tab, then return to Display.

```bash
export DISPLAY=:0
xrandr --current | head -3
window=$(xdotool search --onlyvisible --name '^CaDoodle v' | head -1)
if [ -n "$window" ]; then
  xdotool windowsize "$window" 1840 910
  xdotool getwindowgeometry "$window"
fi
```

The dimensions above fit this monitor. Use the guest resolution printed by `xrandr` when choosing dimensions for a different screen.

## 6. Export the cube and find the file

In CaDoodle, click **Export**, select **Fast STL**, clear **3mf** and **source** if you only want STL, then click **Export…**. I selected the Debian **Documents** folder. CaDoodle created `~/Documents/fruitful_hoverbike/Fruitful_Hoverbike_cube.stl`. I copied it into Android Downloads, which appears in the VM at `/mnt/shared/Download`, and verified that the Windows evidence copy has the same SHA-256.

## Windows ADB fallback used in this session

The SDK's `adb.exe devices -l` showed the live wireless connection. Some other invocations in the Windows automation session failed with `Cannot mkdir '\.android': Permission denied`. I used the local ADB client below to send the same shell and file-transfer requests through the already running ADB server on `127.0.0.1:5037`. It uses the existing workstation pairing. During transfer I pushed to a `.partial` name first, checked its SHA-256 on the phone, and then renamed it to the final installer filename.

```powershell
$python = 'C:\Users\dalex\AppData\Local\Programs\Python\Python314\python.exe'
$client = '.\artifacts\pixel-compatibility\adb-client.py'
& $python $client $serial shell 'getprop ro.product.model'
& $python $client $serial push $deb '/sdcard/Download/CaDoodle-Linux-arm64.deb.partial'
```

Use the SDK commands in steps 1 and 5 when ADB runs normally. The [local ADB client](artifacts/pixel-compatibility/adb-client.py) is retained for reproducing the Windows workaround.

## Evidence from the Windows inspection

- [Debian package metadata](artifacts/pixel-compatibility/evidence/control)
- [Maintainer install script](artifacts/pixel-compatibility/evidence/postinst)
- [SHA-256, launcher, and bundled runtime inspection](artifacts/pixel-compatibility/evidence/package-inspection.txt)
- [ELF interpreter and native dependencies](artifacts/pixel-compatibility/evidence/elf-dependencies.txt)
- [Initial ADB device inventory](artifacts/pixel-compatibility/evidence/adb-devices.txt)
- [Physical Pixel wireless preflight](artifacts/pixel-compatibility/evidence/pixel-preflight.txt)
- [Wireless transfer and checksum](artifacts/pixel-compatibility/evidence/pixel-transfer.txt)
- [Debian guest preflight](artifacts/pixel-compatibility/evidence/guest-preflight.png)
- [Initial guest installation including desktop-menu error](artifacts/pixel-compatibility/evidence/guest-install.log)
- [Successful package configuration](artifacts/pixel-compatibility/evidence/guest-configure.log)
- [CaDoodle first-run updater](artifacts/pixel-compatibility/evidence/guest-updater.png)
- [First launch and Mesa Zink renderer](artifacts/pixel-compatibility/evidence/guest-launch.log)
- [Relaunch and project autosave log](artifacts/pixel-compatibility/evidence/guest-reopen.log)
- [CAD cube in Top view](artifacts/pixel-compatibility/evidence/guest-cube-top.png)
- [Reopened project with the saved cube](artifacts/pixel-compatibility/evidence/guest-cube-reopened.png)
- [Saved project file on the guest](artifacts/pixel-compatibility/evidence/guest-project.log)
- [CaDoodle visible on the external monitor](artifacts/pixel-compatibility/evidence/external-monitor.png)
- [Android task placement on the external display](artifacts/pixel-compatibility/evidence/external-monitor-task.txt)
- [Guest monitor and window dimensions](artifacts/pixel-compatibility/evidence/external-monitor-geometry.log)
- [Exported cube STL](artifacts/pixel-compatibility/evidence/Fruitful_Hoverbike_cube.stl)
- [STL checksum, triangle count, and dimensions](artifacts/pixel-compatibility/evidence/external-stl.txt)
