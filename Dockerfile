FROM ghcr.io/anomalyco/opencode:latest

# --- base tools ---
RUN apk add --no-cache \
    openjdk17-jdk \
    bash git curl wget unzip zip which coreutils procps \
    gcompat libc6-compat

# --- env ---
ENV JAVA_HOME=/usr/lib/jvm/java-17-openjdk
ENV ANDROID_HOME=/opt/android-sdk
ENV GRADLE_HOME=/opt/gradle
ENV PATH="$JAVA_HOME/bin:$GRADLE_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

# --- Android SDK: cmdline-tools ---
RUN mkdir -p "$ANDROID_HOME/cmdline-tools" \
    && wget -q -O /tmp/cmdline-tools.zip \
       https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip \
    && unzip -q /tmp/cmdline-tools.zip -d /tmp/cmdline-tools \
    && mv /tmp/cmdline-tools/cmdline-tools "$ANDROID_HOME/cmdline-tools/latest" \
    && rm /tmp/cmdline-tools.zip

# --- Android SDK: licenses + platform/build-tools (compileSdk 35) ---
RUN yes | sdkmanager --licenses >/dev/null \
    && sdkmanager --install \
       "platform-tools" \
       "platforms;android-35" \
       "build-tools;35.0.0" \
    && rm -rf "$ANDROID_HOME/.temp"

# --- Gradle 8.11.1 (AGP 8.7.3 requires Gradle >= 8.9) ---
RUN wget -q -O /tmp/gradle.zip \
       https://services.gradle.org/distributions/gradle-8.11.1-bin.zip \
    && unzip -q /tmp/gradle.zip -d /opt \
    && mv /opt/gradle-8.11.1 "$GRADLE_HOME" \
    && rm /tmp/gradle.zip
