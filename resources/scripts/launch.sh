#!/bin/bash

##
JAR_FILE="$(find /opt/gattos-lab/run -name gattos-lab-*.jar)"
export PROFILE_PATH="/etc/gattos-lab/application-prod.properties"

java -XX:+UnlockExperimentalVMOptions -Xms128M -Xmx1024M -XX:+UseG1GC -XX:+UseStringDeduplication -XX:+OptimizeStringConcat -XX:+UseCompressedOops -XX:+UseCompactObjectHeaders -XX:+AlwaysPreTouch -XX:+ExitOnOutOfMemoryError -jar "$JAR_FILE"

##
