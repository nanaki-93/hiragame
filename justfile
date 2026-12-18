gradle := env("GRADLE", "./gradlew")
gradle_args := env("GRADLE_ARGS", "--no-daemon")

# List available commands
help:
    @just --list

# Start Kobweb with live rebuilds at http://localhost:8081/hiragame/
run:
    {{ quote(gradle) }} {{ gradle_args }} -PkobwebEnv=DEV :site:kobwebStart --continuous

# Stop the Kobweb development server
stop:
    {{ quote(gradle) }} {{ gradle_args }} :site:kobwebStop

# Build the static production site locally
build:
    {{ quote(gradle) }} {{ gradle_args }} :site:reorganizeOutput
