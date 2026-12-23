#!/bin/sh
# Run as root inside Ubuntu 22.04 (ARM64) on the phone.
set -e
export DEBIAN_FRONTEND=noninteractive

apt-get update
apt-get install -y --no-install-recommends \
  xfce4 xfce4-terminal dbus-x11 tigervnc-standalone-server tigervnc-common \
  yaru-theme-gtk yaru-theme-icon fonts-ubuntu \
  build-essential gdb cmake pkg-config libgtk-3-dev \
  qtcreator qtbase5-dev qt5-qmake \
  ca-certificates wget gnupg

# Sublime Text, from its official repository
wget -qO - https://download.sublimetext.com/sublimehq-pub.gpg \
  | gpg --dearmor --yes -o /etc/apt/trusted.gpg.d/sublimehq.gpg
echo "deb https://download.sublimetext.com/ apt/stable/" \
  > /etc/apt/sources.list.d/sublime-text.list
apt-get update
apt-get install -y sublime-text

# Desktop session with the Ubuntu look
mkdir -p "$HOME/.vnc"
cat > "$HOME/.vnc/xstartup" <<'X'
#!/bin/sh
(sleep 5
 xfconf-query -c xsettings -p /Net/ThemeName -n -t string -s Yaru
 xfconf-query -c xsettings -p /Net/IconThemeName -n -t string -s Yaru
 xfconf-query -c xfwm4 -p /general/theme -s Yaru) &
exec dbus-launch --exit-with-session startxfce4
X
chmod +x "$HOME/.vnc/xstartup"

echo "Done. Set a password with: vncpasswd"
echo "Then start with: vncserver :1 -localhost yes -geometry 1280x720"
