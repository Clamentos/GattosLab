#!/bin/bash

##
#    /etc/gattos-lab/                                configs                                            755 (drwx r-x r-x) root root
#    ├── application-prod.properties                 [installed by the deploy script]                   644 (-rw- r-- r--) root root
#    └── keystore.p12                                [installed by the certbot hook ]                   400 (-r-- --- ---) gattoslab gattoslab-group

#                                     [entire structure is installed by the deploy script]
#    /srv/gattos-lab/                                frontend resource files                            755 (drwx r-x r-x) root root
#    ├── public/                                                                                        755 (drwx r-x r-x) root root
#    |   └── ...                                                                                        444 (-r-- r-- r--) root root
#    ├── mta-sts/                                                                                       755 (drwx r-x r-x) root root
#    |   └── ...                                                                                        444 (-r-- r-- r--) root root
#    ├── dashboard/                                                                                     755 (drwx r-x r-x) root root
#    |   └── ...                                                                                        444 (-r-- r-- r--) root root
#    └── ...                                                                                            {same pattern as the others}

#                        [entire structure is automatically generated and handled by the application]
#    /var/gattos-lab/                                observability data                                 755 (drwx r-x r-x) gattoslab gattoslab-group
#    ├── logs/                                                                                          755 (drwx r-x r-x) gattoslab gattoslab-group
#    |   └── ...                                                                                        644 (-rw- r-- r--) gattoslab gattoslab-group
#    ├── requests/                                                                                      755 (drwx r-x r-x) gattoslab gattoslab-group
#    |   └── ...                                                                                        644 (-rw- r-- r--) gattoslab gattoslab-group
#    ├── system/                                                                                        755 (drwx r-x r-x) gattoslab gattoslab-group
#    |   └── ...                                                                                        644 (-rw- r-- r--) gattoslab gattoslab-group
#    └── blocklist/                                                                                     755 (drwx r-x r-x) gattoslab gattoslab-group
#        ├── ipv4s.txt                                                                                  644 (-rw- r-- r--) gattoslab gattoslab-group
#        └── ipv6s.txt                                                                                  644 (-rw- r-- r--) gattoslab gattoslab-group

#    /opt/gattos-lab/                                build & run                                        755 (drwx r-x r-x) root root
#    ├── last-deploy.txt                             [written by the deploy script  ]                   644 (-rw- r-- r--) root root
#    ├── run/                                                                                           755 (drwx r-x r-x) root root
#    |   └── gattoslab.x.y.z.jar                     [installed by the deploy script]                   644 (-rw- r-- r--) root root
#    └── build/                                                                                         755 (drwx r-x r-x) root root
#        ├── deploy.sh                               [managed manually (from repo)  ]                   755 (-rwx r-x r-x) root root
#        ├── launch.sh                               [managed manually (from repo)  ]                   755 (-rwx r-x r-x) root root
#        ├── seed.sh                                 [managed manually (from repo)  ]                   755 (-rwx r-x r-x) root root
#        ├── secrets/                                [created by seed.sh            ]                   750 (drwx r-x ---) root root
#        |   └── ...                                 [managed manually              ]                   640 (-rw- r-- ---) root root
#        ├── staging/                                [scratch space, this script    ]                   755 (drwx r-x r-x) root root
#        └── repository/                             raw git repo                                       {whatever git does...}
#            └── ...

#    /etc/systemd/system/gattos-lab.service          systemd service config                             644 (-rw- r-- r--) root root

##
GIT_URL="${GIT_URL:-https://github.com/Clamentos/GattosLab.git}"
GIT_REF="${GIT_REF:-main}"
SHUTDOWN_TIMEOUT_SECS="${SHUTDOWN_TIMEOUT_SECS:-30}"
STARTUP_TIMEOUT_SECS="${STARTUP_TIMEOUT_SECS:-60}"

APP_USER="gattoslab"
APP_USER_GROUP="gattoslab-group"
BASE_DIR="/opt/gattos-lab"
BUILD_DIR="$BASE_DIR/build"
REPO_DIR="$BUILD_DIR/repository"
STAGING_DIR="$BUILD_DIR/staging"
SECRETS_DIR="$BUILD_DIR/secrets"
RUN_DIR="$BASE_DIR/run"
CONFIG_DIR="/etc/gattos-lab"
SITE_DIR="/srv/gattos-lab"
STATE_DIR="/var/gattos-lab"
SERVICE_NAME="gattos-lab.service"
SERVICE_FILE="/etc/systemd/system/$SERVICE_NAME"
PROFILE_NAME="application-prod.properties"
JAR_PREFIX="gattoslab"

BOLD_PRINT="\e[1;37m"
RED_PRINT="\e[1;31m"
YELLOW_PRINT="\e[1;33m"
GREEN_PRINT="\e[1;32m"
RESET_COLORS="\e[0m"

##
function log_section() { echo -e "$BOLD_PRINT=> $1$RESET_COLORS"; }
function log_step() { echo -e "$YELLOW_PRINT--> $1$RESET_COLORS"; }
function log_success() { echo -e "$GREEN_PRINT---> $1$RESET_COLORS"; }
function log_warn() { echo -e "$YELLOW_PRINT---> WARNING: $1$RESET_COLORS"; }
function fail() { echo -e "$RED_PRINT---> ERROR: $1$RESET_COLORS" >&2; exit 1; }

##..
function preliminary_checks() {

    if [ "$(id -u)" -ne 0 ]; then fail "this script must run as root"; fi

    for command in git mvn java systemctl find sed grep xargs mapfile html-minifier-next; do

        command -v "$1" > /dev/null 2>&1 || fail "'$1' is required but was not found on the PATH" "$command";
    done
}

##..
function require_path() {

    if [ ! -d "$1" ]; then fail "missing directory '$1', run the seed script on this machine first"; fi
}

##..
function require_service() {

    if [ ! -f "$SERVICE_FILE" ]; then fail "missing service file '$SERVICE_FILE', install it before deploying"; fi
}

##..
function fetch_repository() {

    log_step "Cloning '$GIT_REF' from $GIT_URL ..."

    rm -rf -- "$REPO_DIR"
    mkdir -p -- "$(dirname "$REPO_DIR")"
    git clone --depth 1 --branch "$GIT_REF" --single-branch "$GIT_URL" "$REPO_DIR"

    log_success "Cloning successfull"
}

##..
function build_application() {

    log_step "Building the application with maven ..."

    local installedVersion="$(java --version 2>&1 | grep -oP '(?<=version ")[0-9]+|(?<=openjdk )[0-9]+' | head -n 1)"
    local buildVersion="$(mvn -f "$REPO_DIR" help:evaluate -Dexpression=maven.compiler.release -q -DforceStdout)"

    if [ "$installedVersion" -lt "$buildVersion" ]; then fail "installed java version ($installedVersion) is earlier than the build one ($buildVersion)"; fi

    (
        cd "$REPO_DIR"
        mvn -B -DskipTests clean package

    ) || fail "the maven build failed"

    NEW_JAR="$(find "$REPO_DIR/target" -maxdepth 1 -type f -name "${JAR_PREFIX}-*.jar")"
    NEW_JAR_NAME="$(basename "$NEW_JAR")"

    log_success "Build finished"
}

##..
function stage_deployment() {

    log_step "Staging the new tree in '$STAGING_DIR' ..."

    rm -rf -- "$STAGING_DIR"
    mkdir -p -- "$STAGING_DIR/etc" "$STAGING_DIR/srv" "$STAGING_DIR/run"

    install -d -m 0755 -o root -g root "$STAGING_DIR/etc"
    install -m 0644 -o root -g root "$REPO_DIR/properties/$PROFILE_NAME" "$STAGING_DIR/etc/$PROFILE_NAME"

    local directory="$(find "$REPO_DIR/site/" -mindepth 1 -maxdepth 1 -type d -printf '%f\n')"

    for dir in $directory; do

        cp -a -- "$REPO_DIR/site/$dir" "$STAGING_DIR/srv/$dir"
    done

    find "$STAGING_DIR/srv" -type d -exec chmod 0755 {} +
    find "$STAGING_DIR/srv" -type f -exec chmod 0444 {} +
    chown -R root:root "$STAGING_DIR/srv"
    install -m 0644 -o "$APP_USER" -g "$APP_USER_GROUP" "$NEW_JAR" "$STAGING_DIR/run/$NEW_JAR_NAME"

    log_success "Staged etc/, srv/ and run/"
}

##..
function stop_service() {

    log_step "Stopping '$SERVICE_NAME' ..."

    if ! systemctl is-active --quiet "$SERVICE_NAME"; then

        log_warn "the service was not active"
        return 0
    fi

    systemctl stop "$SERVICE_NAME"
    local waited=0

    while systemctl is-active --quiet "$SERVICE_NAME"; do

        if [ "$waited" -ge "$SHUTDOWN_TIMEOUT_SECS" ]; then

            fail "the service did not stop within ${SHUTDOWN_TIMEOUT_SECS}s"
            return 1
        fi

        sleep 1
        waited=$((waited + 1))

    done

    log_success "Service stopped after ${waited}s"
}

##..
function swap_staged_tree() {

    log_step "Swapping the staged tree into place"

    rm -rf -- "$SITE_DIR"
    mv -- "$STAGING_DIR/srv" "$SITE_DIR"

    rm -f -- "$CONFIG_DIR/$PROFILE_NAME"
    mv -- "$STAGING_DIR/etc/$PROFILE_NAME" "$CONFIG_DIR"

    rm -f -- "$RUN_DIR"/"$JAR_PREFIX"-*.jar
    mv -- "$STAGING_DIR/run/$NEW_JAR_NAME" "$RUN_DIR/$NEW_JAR_NAME"

    log_success "Live tree replaced"
}

##..
function apply_ownership_and_permissions() {

    log_step "Applying ownership and permissions ..."

    install -d -m 0755 -o root -g root "$CONFIG_DIR" "$BUILD_DIR" "$RUN_DIR"

    chown root:root "$CONFIG_DIR" "$SITE_DIR" "$RUN_DIR" "$BUILD_DIR"
    chmod 0755 "$CONFIG_DIR" "$SITE_DIR" "$RUN_DIR" "$BUILD_DIR"

    chown root:root "$CONFIG_DIR/$PROFILE_NAME"
    chmod 0644 "$CONFIG_DIR/$PROFILE_NAME"

    chown -R root:root "$SITE_DIR"
    find "$SITE_DIR" -type d -exec chmod 0755 {} +
    find "$SITE_DIR" -type f -exec chmod 0444 {} +

    chown "$APP_USER:$APP_USER_GROUP" "$STATE_DIR" 2> /dev/null || true
    chmod 0755 "$STATE_DIR" 2> /dev/null || true

    if [ -f "$CONFIG_DIR/keystore.p12" ]; then

        chown "$APP_USER:$APP_USER_GROUP" "$CONFIG_DIR/keystore.p12"
        chmod 0400 "$CONFIG_DIR/keystore.p12"

        log_success "Normalised '$CONFIG_DIR/keystore.p12'"

    else

        fail "'$CONFIG_DIR/keystore.p12' is not present yet, run the certbot hook"
    fi

    log_success "Ownership and permissions applied"
}

##..
function start_service() {

    local waited=0

    log_step "Starting '$SERVICE_NAME' ..."
    systemctl start "$SERVICE_NAME" || true

    while ! systemctl is-active --quiet "$SERVICE_NAME"; do

        if [ "$waited" -ge "$STARTUP_TIMEOUT_SECS" ]; then

            fail "the service did not start within ${STARTUP_TIMEOUT_SECS}s"
        fi

        sleep 1
        waited=$((waited + 1))

    done

    log_success "Service activated (pid '$(systemctl show -p MainPID --value "$SERVICE_NAME")') after ${waited}s"
}

##..
function cleanup() {

    rm -rf -- "$STAGING_DIR"
    rm -rf -- "$REPO_DIR"
}

##
set -euo pipefail
umask 022

##..
log_section "PROJECT CHECKS"

require_path "$CONFIG_DIR"
require_path "$SITE_DIR"
require_path "$RUN_DIR"
require_path "$SECRETS_DIR"
require_path "$STATE_DIR"
require_service

log_success "Checks ok"

##..
log_section "PROJECT BUILD"

fetch_repository
build_application

##..
log_section "PROJECT DEPLOY"

stage_deployment
stop_service
swap_staged_tree
apply_ownership_and_permissions
start_service
cleanup

log_success "Deploy complete"

##
