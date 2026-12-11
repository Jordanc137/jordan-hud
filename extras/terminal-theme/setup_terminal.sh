#!/data/data/com.termux/files/usr/bin/bash
# ============================================================
#  JORDAN HUD - TERMINAL THEME (optional companion)
#  Turns Termux into a real terminal styled to match the HUD
#  launcher (cyan/amber colors, boot banner, handy aliases).
#  Everything it installs is free and open source.
#
#  Usage (inside Termux):
#    bash setup_terminal.sh
#  Then fully close and reopen Termux.
# ============================================================

set -e

CYAN="\033[38;2;77;242;255m"
AMBER="\033[38;2;255;179;71m"
RESET="\033[0m"

echo -e "${CYAN}"
echo "=============================================="
echo "   STARTING JORDAN HUD TERMINAL SETUP"
echo "=============================================="
echo -e "${RESET}"

# --- 1. Update repos and install base packages ---
echo -e "${AMBER}[1/6] Updating packages...${RESET}"
pkg update -y && pkg upgrade -y

echo -e "${AMBER}[2/6] Installing tools (Python, Git, networking, etc)...${RESET}"
pkg install -y \
    python \
    git \
    nodejs \
    openssh \
    nmap \
    curl \
    wget \
    vim \
    nano \
    htop \
    tree \
    figlet \
    toilet \
    cmatrix \
    neofetch \
    termux-api \
    whois \
    net-tools \
    openssl-tool

# --- 2. Termux config folder ---
mkdir -p ~/.termux

echo -e "${AMBER}[3/6] Applying the HUD color palette...${RESET}"
cat > ~/.termux/colors.properties << 'EOF'
background=#05080a
foreground=#4df2ff
cursor=#4df2ff
color0=#05080a
color1=#ff5c5c
color2=#4df2ff
color3=#ffb347
color4=#4df2ff
color5=#ffb347
color6=#8fe6f2
color7=#eafbff
color8=#1c6e78
color9=#ff5c5c
color10=#4df2ff
color11=#ffb347
color12=#4df2ff
color13=#ffb347
color14=#8fe6f2
color15=#eafbff
EOF

cat > ~/.termux/termux.properties << 'EOF'
extra-keys = [[ \
  {key: ESC, popup: {macro: "CTRL c", display: "Cancel"}}, \
  'TAB', \
  {key: CTRL, popup: 'ALT'}, \
  {key: '/', popup: '|'}, \
  'LEFT', 'DOWN', 'UP', 'RIGHT' \
]]
use-black-ui = true
bell-character = ignore
EOF

# --- 3. Monospace font (JetBrains Mono) ---
echo -e "${AMBER}[4/6] Downloading font (falls back to system font on failure)...${RESET}"
curl -fsSL -o ~/.termux/font.ttf \
  "https://github.com/JetBrains/JetBrainsMono/raw/master/fonts/ttf/JetBrainsMono-Regular.ttf" \
  || echo "Could not download the font, continuing with the default one."

termux-reload-settings 2>/dev/null || true

# --- 4. HUD-style boot banner ---
echo -e "${AMBER}[5/6] Creating the boot sequence...${RESET}"
cat > ~/.hud_boot.sh << 'BOOTEOF'
#!/data/data/com.termux/files/usr/bin/bash
C="\033[38;2;77;242;255m"
A="\033[38;2;255;179;71m"
D="\033[38;2;28;110;120m"
R="\033[0m"

clear
echo -e "${C}"
figlet -f small "JORDAN HUD" 2>/dev/null || echo "JORDAN HUD"
echo -e "${D}------------------------------------------------------------${R}"
echo -e "${A}>> OPERATOR TERMINAL${R}  -  $(date '+%a %d %b %Y  %H:%M:%S')"

BAT=$(termux-battery-status 2>/dev/null | grep percentage | grep -o '[0-9]*' | head -1)
if [ -n "$BAT" ]; then
  echo -e "${A}>> POWER: ${BAT}%${R}"
fi

echo -e "${A}>> UPTIME:${R} $(uptime -p 2>/dev/null || echo 'n/a')"
IP=$(ip addr show wlan0 2>/dev/null | grep 'inet ' | awk '{print $2}')
[ -n "$IP" ] && echo -e "${A}>> LOCAL IP: ${IP}${R}"
echo -e "${D}------------------------------------------------------------${R}"
echo -e "${C}Terminal ready. Type 'help' to see the commands.${R}"
echo ""
BOOTEOF
chmod +x ~/.hud_boot.sh

# --- 5. .bashrc with prompt, aliases and banner ---
echo -e "${AMBER}[6/6] Configuring prompt and shortcuts...${RESET}"
if ! grep -q "hud_boot.sh" ~/.bashrc 2>/dev/null; then
cat >> ~/.bashrc << 'RCEOF'

# ===== JORDAN HUD TERMINAL =====
bash ~/.hud_boot.sh

export PS1='\[\033[38;2;255;179;71m\]HUD\[\033[38;2;28;110;120m\]@\[\033[38;2;77;242;255m\]terminal\[\033[0m\]:\[\033[38;2;143;230;242m\]\w\[\033[0m\]\$ '

alias ll='ls -lah --color=auto'
alias update='pkg update -y && pkg upgrade -y'
alias myip='curl -s ifconfig.me && echo'
alias ports='netstat -tulnp 2>/dev/null || netstat -tuln'
alias scan='nmap -sn'
alias sysinfo='neofetch'
alias matrix='cmatrix -C cyan'
alias help='echo -e "\
ll         - list files\n\
update     - update packages\n\
myip       - show your public IP\n\
ports      - show open ports on this device\n\
scan <net> - scan your own network, e.g. scan 192.168.1.0/24\n\
sysinfo    - system information (neofetch)\n\
matrix     - Matrix effect in the terminal"'
# ===== END JORDAN HUD TERMINAL =====
RCEOF
fi

echo -e "${CYAN}"
echo "=============================================="
echo "  SETUP COMPLETE"
echo "  Fully close and reopen Termux to see"
echo "  the JORDAN HUD startup sequence."
echo "=============================================="
echo -e "${RESET}"
