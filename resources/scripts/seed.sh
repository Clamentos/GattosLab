#!/bin/bash

##
# Put in directory: /opt/gattos-lab/build
# Permissions: 744 (-rwx r-- r--) root root

##
APP_USER="gattoslab"
APP_USER_GROUP="gattoslab-group"

CONFIG_DIR="/etc/gattos-lab"
SITE_DIR="/srv/gattos-lab"
STATE_DIR="/var/gattos-lab"
BASE_DIR="/opt/gattos-lab"
BUILD_DIR="$BASE_DIR/build"
RUN_DIR="$BASE_DIR/run"
SECRETS_DIR="$BUILD_DIR/secrets"

SERVICE_NAME="gattos-lab.service"
SERVICE_FILE="/etc/systemd/system/$SERVICE_NAME"
PROFILE_NAME="application-prod.properties"
NOLOGIN_SHELL="/usr/sbin/nologin"

BOLD_PRINT="\e[1;37m"
RED_PRINT="\e[1;31m"
YELLOW_PRINT="\e[1;33m"
GREEN_PRINT="\e[1;32m"
RESET_COLORS="\e[0m"

##
function log_section () { echo -e "\n$BOLD_PRINT=> $1$RESET_COLORS"; }
function log_success() { echo -e "$GREEN_PRINT---> $1$RESET_COLORS"; }
function log_info() { echo -e "$1"; }
function log_warn() { echo -e "$YELLOW_PRINT---> WARNING: $1$RESET_COLORS"; }

##..
function ensure_group() {

    log_section "Checking '$APP_USER_GROUP'"

    if getent group "$APP_USER_GROUP" > /dev/null; then

        local gid
        gid="$(getent group "$APP_USER_GROUP" | cut -d: -f3)"

        if [ "$gid" -lt 1000 ]; then log_success "System group already present (gid $gid)"
        else log_warn "Group exists but is not a system group (gid $gid)"; fi

    else

        log_info "Creating system group '$APP_USER_GROUP'"
        groupadd --system "$APP_USER_GROUP"
        log_success "Created system group '$APP_USER_GROUP'"
    fi
}

##..
function ensure_user() {

    log_section "Checking '$APP_USER'"

    if id -u "$APP_USER" > /dev/null 2>&1; then

        log_info "User already exists, verifying its flags..."
        local shell home memberships

        shell="$(getent passwd "$APP_USER" | cut -d: -f7)"
        home="$(getent passwd "$APP_USER" | cut -d: -f6)"

        if [ "$shell" != "$NOLOGIN_SHELL" ]; then log_warn "Login shell is '$shell', not '$NOLOGIN_SHELL' (FIXIT: usermod --shell $NOLOGIN_SHELL $APP_USER)"
        else log_success "Shell is '$NOLOGIN_SHELL' (no interactive login)"; fi

        if [ -d "$home" ]; then log_warn "Home directory '$home' exists (a service account should not have one)"
        else log_success "No home directory"; fi

        if passwd -S "$APP_USER" 2> /dev/null | grep -q ' L '; then log_success "Account is locked"
        else log_warn "Account is not locked (FIXIT: usermod --lock $APP_USER)"; fi

        memberships="$(id -nG "$APP_USER")"

        for privilegedGroup in sudo wheel admin root; do

            if echo " $memberships " | grep -q " $privilegedGroup "; then

                log_warn "'$APP_USER' is a member of '$privilegedGroup' (FIXIT: gpasswd -d $APP_USER $privilegedGroup)"
            fi
        done

        if ! id -nG "$APP_USER" | grep -qw "$APP_USER_GROUP"; then log_warn "'$APP_USER' is not a member of '$APP_USER_GROUP'"
        else log_success "Primary/secondary group membership is correct"; fi

    else

        useradd \
            --system \
            --gid "$APP_USER_GROUP" \
            --home-dir /nonexistent \
            --no-create-home \
            --shell "$NOLOGIN_SHELL" \
            --comment "Gatto's Lab service account" \
            "$APP_USER"

        usermod --lock "$APP_USER" 2> /dev/null || passwd -l "$APP_USER"
        log_success "Created locked system user '$APP_USER' (no home, no login shell, no sudo)"
    fi
}

##..
function ensure_directory() {

    local path="$1"
    local mode="$2"
    local owner="$3"
    local group="$4"
    local actualMode
    local actualOwner
    local actualGroup

    if [ ! -d "$path" ]; then

        mkdir -p -- "$path"
        log_success "Created '$path'"
    fi

    read -r actualMode actualOwner actualGroup < <(stat -L -c '%a %U %G' -- "$path")

    if [ "$actualMode" != "$mode" ] || [ "$actualOwner" != "$owner" ] || [ "$actualGroup" != "$group" ]; then

        chown "$owner:$group" -- "$path"
        chmod "$mode" -- "$path"

        log_success "Corrected '$path' ($actualMode/$actualOwner:$actualGroup -> $mode/$owner:$group)"

    else

        log_info "'$path' already matches $mode/$owner:$group"
    fi
}

##..
function ensure_directory_tree() {

    log_section "Directory skeleton"

    ensure_directory "$CONFIG_DIR" 0755 root root
    ensure_directory "$SITE_DIR" 0755 root root
    ensure_directory "$STATE_DIR" 0755 "$APP_USER" "$APP_USER_GROUP"

    local directory

    for directory in logs requests system blocklist; do

        ensure_directory "$STATE_DIR/$directory" 0755 "$APP_USER" "$APP_USER_GROUP"
    done

    ensure_directory "$BASE_DIR" 0755 root root
    ensure_directory "$BUILD_DIR" 0755 root root
    ensure_directory "$RUN_DIR" 0755 root root

    if [ ! -d "$SECRETS_DIR" ]; then

        mkdir -p -- "$SECRETS_DIR"
        log_success "Created '$SECRETS_DIR'"
    fi

    chown root:root -- "$SECRETS_DIR"
    chmod 0750 -- "$SECRETS_DIR"

    log_info "'$SECRETS_DIR' is 0750 root:root"
}

##..
function report() {

    log_section "Summary"
    local path

    for path in "$CONFIG_DIR" "$SITE_DIR" "$STATE_DIR" "$BASE_DIR" "$BUILD_DIR" "$RUN_DIR" "$SECRETS_DIR"; do

        if [ -e "$path" ]; then log_info "$(stat -L -c '%A %U:%G  %n' -- "$path")"
        else log_warn "missing '$path'"; fi
    done

    echo -e "\n"
    log_info "Manual intervention:"
    log_info "  1. place the secret files (as 0640 root:root) into '$SECRETS_DIR' according to the application properties and the service definition"
    log_info "  2. install the certbot hook: cp gattos-lab-keystore-regen.sh /etc/letsencrypt/renewal-hooks/deploy/ and run it to generate the keystore.p12"
    log_info "  3. install the systemd service and then do systemctl enable --now $SERVICE_NAME"
    log_info "  4. install deploy.sh, launch.sh and seed.sh scripts from the repo in $BUILD_DIR"
}

##
set -euo pipefail
umask 022

if [ "$(id -u)" -ne 0 ]; then

    echo -e "$RED_PRINT---> ERROR: this script must run as root$RESET_COLORS" >&2
    exit 1
fi

ensure_group
ensure_user
ensure_directory_tree
report

##
