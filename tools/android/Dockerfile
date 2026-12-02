# SDK versions match app/build.gradle.kts. No emulator, NDK, IDE, or USB access.
FROM eclipse-temurin:21-jdk-jammy@sha256:d8f38a1b0dd10ea48bfdd161614157d29ef6154ca86371446dcd54cadcda8faf

ENV ANDROID_HOME=/opt/android-sdk \
    SDK_BUILD_TOOLS_VERSION=37.0.0 \
    GRADLE_USER_HOME=/home/builder/.gradle \
    ANDROID_USER_HOME=/home/builder/.android \
    HOME=/home/builder \
    JAVA_TOOL_OPTIONS="-Duser.home=/home/builder -XX:ActiveProcessorCount=2"
ENV PATH="/opt/android-sdk/cmdline-tools/23.0/bin:/opt/android-sdk/build-tools/37.0.0:${PATH}"

RUN apt-get update \
    && apt-get install -y --no-install-recommends git python3 unzip \
    && rm -rf /var/lib/apt/lists/*

RUN curl --fail --location --retry 3 \
        https://dl.google.com/android/repository/commandlinetools-linux-16111833_latest.zip \
        --output /tmp/commandline-tools.zip \
    && echo '0877a1d048fe4a24efe2eff536ca4223f7adeb58648bb81909d33c446918cfa8  /tmp/commandline-tools.zip' | sha256sum --check \
    && mkdir -p /opt/android-sdk/cmdline-tools \
    && unzip -q /tmp/commandline-tools.zip -d /tmp/android-tools \
    && mv /tmp/android-tools/cmdline-tools /opt/android-sdk/cmdline-tools/23.0 \
    && rm -rf /tmp/commandline-tools.zip /tmp/android-tools

# Building this image accepts the Google Android SDK license for these packages.
# Use finite input so sdkmanager's exit status remains the pipeline status.
RUN printf 'y\ny\ny\ny\ny\n' | sdkmanager --sdk_root=/opt/android-sdk \
        'platforms;android-37.0' 'build-tools;37.0.0'

# AGP checks that this package exists even for a build without device access.
RUN printf 'y\ny\n' | sdkmanager --sdk_root=/opt/android-sdk 'platform-tools'

RUN mkdir -p /home/builder \
    && chmod -R a+rX /opt/android-sdk

WORKDIR /workspace
USER 1000:1000
ENTRYPOINT []
CMD ["bash"]
