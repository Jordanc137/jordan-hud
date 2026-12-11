# Terminal theme (optional)

A companion script that themes [Termux](https://termux.dev) to match the
JORDAN HUD launcher: cyan/amber palette, a boot banner, a custom prompt and a
few handy aliases. Completely optional and independent from the launcher app.

### Install
1. Install Termux (from F-Droid or GitHub — the Play Store build is outdated).
2. Copy `setup_terminal.sh` into Termux (or clone the repo there).
3. Run it, then fully close and reopen Termux:
   ```bash
   bash setup_terminal.sh
   ```

Everything it installs (Python, Git, nmap, neofetch, etc.) is free and open
source. The script only touches your Termux home config (`~/.termux`,
`~/.bashrc`, `~/.hud_boot.sh`); it makes no changes to the launcher app.
