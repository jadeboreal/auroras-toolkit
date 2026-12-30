#!/bin/sh
set -eu
cd -- "$(dirname -- "$0")"
if [ "$#" -eq 0 ]; then
    printf 'Aurora Toolkit Desktop\n\n[1] Install for this desktop user\n[2] Copy a portable version to a directory\nChoose 1 or 2: '
    read -r choice
    case "$choice" in
        1) set -- --install ;;
        2)
            printf 'Destination directory: '
            read -r destination
            set -- --portable "$destination"
            ;;
        *) exit 1 ;;
    esac
fi
case "$1" in
    --install)
        [ "$#" -eq 1 ] || exit 1
        mkdir -p "$HOME/.local/bin" "${XDG_DATA_HOME:-$HOME/.local/share}/applications"
        install -m 755 aurora-toolkit-desktop "$HOME/.local/bin/aurora-toolkit-desktop"
        case "$HOME" in
            *['"\`$%']*) printf '%s\n' "Installed to $HOME/.local/bin. Launch the executable directly on this system."; exit 0 ;;
        esac
        cat > "${XDG_DATA_HOME:-$HOME/.local/share}/applications/dev.aurora.Toolkit.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=Aurora Toolkit Desktop
Comment=Manage Android devices over ADB
Exec="$HOME/.local/bin/aurora-toolkit-desktop"
Icon=phone
Terminal=false
Categories=Utility;
EOF
        printf '%s\n' "Installed to $HOME/.local/bin/aurora-toolkit-desktop"
        ;;
    --portable)
        [ "$#" -eq 2 ] && [ -n "$2" ] || exit 1
        mkdir -p -- "$2"
        install -m 755 aurora-toolkit-desktop "$2/aurora-toolkit-desktop"
        printf '%s\n' "Portable copy saved to $2/aurora-toolkit-desktop"
        ;;
    *)
        printf '%s\n' 'Usage: setup-linux.sh [--install | --portable DIRECTORY]' >&2
        exit 1
        ;;
esac
