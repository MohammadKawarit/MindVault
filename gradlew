#!/usr/bin/env sh

##############################################################################
##
##  Gradle wrapper script for UNIX-like systems.
##  ----------------------------------------------------------------------------
##  USAGE: ./gradlew [option...] [task...]
##  ----------------------------------------------------------------------------
##  This script is used to execute the Gradle build system.
##
##  See http://www.gradle.org/ for more information.
##
##############################################################################

# Determine the Java command to use to start the JVM.
if [ -n "$JAVA_HOME" ] ; then
    if [ -x "$JAVA_HOME/jre/sh/java" ] ; then
        # IBM's JDK on AIX uses "$JAVA_HOME/jre/sh/java" as the system Java executable.
        JAVACMD="$JAVA_HOME/jre/sh/java"
    else
        JAVACMD="$JAVA_HOME/bin/java"
    fi
    if [ ! -x "$JAVACMD" ] ; then
        die "ERROR: JAVA_HOME is set to an invalid directory: $JAVA_HOME

Please set the JAVA_HOME environment variable to the root directory of your Java installation."
    fi
else
    JAVACMD="java"
    which java >/dev/null 2>&1 || die "ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH.

Please set the JAVA_HOME environment variable to the root directory of your Java installation, or add the directory containing the 'java' executable to your PATH."
fi

# Determine the script directory.
SCRIPT_DIR="`dirname "$0"`"

# Add default JVM options here. You can also use JAVA_OPTS and GRADLE_OPTS to pass JVM options to this script.
DEFAULT_JVM_OPTS=""

APP_NAME="Gradle"
APP_BASE_NAME="gradle"
APP_HOME="$SCRIPT_DIR"

# Resolve the wrapper path
WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

exec "$JAVACMD" $DEFAULT_JVM_OPTS $JAVA_OPTS $GRADLE_OPTS -classpath "$WRAPPER_JAR" org.gradle.wrapper.GradleWrapperMain "$@"