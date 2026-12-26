# My Userland

An Android app that runs Ubuntu 22.04 (ARM64) with proot. No root and no laptop needed.
The desktop is XFCE, viewed with a VNC app on the same phone.

Developed and tried on an OPPO CPH2895 with Android 16.

## Status

| Feature | State |
|---|---|
| Install Ubuntu Base 22.04 inside the app | Works |
| `apt-get`, installing packages | Works |
| GTK 3 apps | Works |
| XFCE desktop with Yaru theme and icons, in AVNC | Works |
| Qt Creator 6.0.2 | Opens (shared memory warning seen) |
| Sublime Text | Opens |
| Commands keep running in the background | Works |
| Automatic copy of saved files to the phone (0.8) | Built, not yet tested on a phone |

## 1. Install the app

1. Open **Releases** and download `my-userland.apk` from the newest build.
2. Install it. To update, install over the old app. **Uninstalling deletes Ubuntu and everything in it.**
3. Allow notifications and storage access.
4. Tap **Install Ubuntu 22.04** and wait for "Ubuntu is installed."

## 2. Install the desktop and tools

Paste each command into the app, tap **Run**, and wait for `exit code 0`.

```
apt-get update
```

```
apt-get -o Acquire::Retries=10 install -y build-essential
```

```
apt-get -o Acquire::Retries=10 install -y tigervnc-standalone-server
```

```
apt-get -o Acquire::Retries=10 install -y --no-install-recommends xfce4 xfce4-terminal dbus-x11 yaru-theme-gtk yaru-theme-icon fonts-ubuntu
```

```
apt-get -o Acquire::Retries=10 install -y --no-install-recommends qtcreator qtbase5-dev qt5-qmake cmake gdb
```

Sublime Text (commercial software, from its official repository):

```
apt-get install -y --no-install-recommends ca-certificates wget && mkdir -p /etc/apt/keyrings && wget -qO /etc/apt/keyrings/sublimehq-pub.asc https://download.sublimetext.com/sublimehq-pub.gpg && echo "deb [signed-by=/etc/apt/keyrings/sublimehq-pub.asc] https://download.sublimetext.com/ apt/stable/" > /etc/apt/sources.list.d/sublime-text.list && apt-get update && apt-get install -y sublime-text
```

## 3. Start the desktop

```
rm -f /tmp/.X1-lock /tmp/.X11-unix/X1; Xtigervnc :1 -localhost -SecurityTypes None -geometry 720x1280 & sleep 3; DISPLAY=:1 dbus-run-session sh -c '(sleep 8; xfconf-query -c xsettings -p /Net/ThemeName -n -t string -s Yaru; xfconf-query -c xsettings -p /Net/IconThemeName -n -t string -s Yaru) & startxfce4'
```

1. Install **AVNC** on the phone.
2. Add a server: host `127.0.0.1`, port `5901`, no password.
3. Connect. To type, open the AVNC toolbar and tap the keyboard icon.

For landscape, use `-geometry 1280x720`. To shut the desktop down, tap **Stop all commands**.

The VNC server has no password. It only accepts connections from this phone, but other apps on the phone can connect while it runs.

## 4. Your files

Files live in the app's private storage, under `/root`.

While the app is running, version 0.8 copies them to **Downloads/MyUserland**:

- `latest/` has the newest copy of each file, plus the folders.
- `history/<date>/` has the last version of each file changed that day.

Hidden files, links and files over 20 MB are skipped. Deleting a file in Ubuntu does not delete the phone copy.
Other apps with storage access can read these copies. Copy them off the phone from time to time.

## If something goes wrong

- **The desktop disconnects (`exit code 137`):** the cause is not confirmed. On Android 14 or later, try **Developer options → Disable child process restrictions**, and charge the phone.
- **`Network is unreachable`:** check Wi-Fi and run the command again.
- **`Could not get lock`:** another install is still running.
- **`groups: cannot find name for group ID`:** harmless.

## Building

GitHub Actions builds the APK on every push and publishes it as a pre-release.

To keep updates installable over each other, add two repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | Base64 of a PKCS12 keystore with the key alias `myuserland` |
| `KEYSTORE_PASSWORD` | Its password |

Without them the build uses a throwaway key. **Never commit the keystore or password.** Keep a private backup.

The app targets SDK 28 so that proot can run programs from the app's own folder.
proot is GPL software, fetched from the Termux package repository by `scripts/fetch-proot.sh`.

`scripts/setup-desktop.sh` is an early draft and is not used by the app. Follow the steps above instead.

## Planned

- **Start desktop** button
- Ready-made Ubuntu image, so no downloads are needed on the phone
- Built-in desktop viewer
- Own GTK IDE and a small WebKitGTK browser
- Laptop USB image
