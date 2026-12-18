gradle := env("GRADLE", "./gradlew")
gradle_args := env("GRADLE_ARGS", "--no-daemon")
hosting_root := "site/build/dist/js/productionExecutable/public"
firebase_cli := "npx --yes firebase-tools@15.39.0"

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

# Run the same content, Kotlin and offline tests as CI
test:
    cmp backend/migration/question.csv content-source/legacy/question.csv
    python3 -B tools/convert_legacy_content.py --input content-source/legacy/question.csv --topic-map content-source/topic-map.json --output content-source/drafts/legacy
    python3 -B -m unittest discover -s tools -p 'test_*.py'
    python3 -B tools/validate_content.py site/src/jsMain/resources/public/content --review-root content-source/review-notes
    python3 -B tools/validate_mockups.py .mockups --stage complete
    {{ quote(gradle) }} {{ gradle_args }} :shared:jsNodeTest :site:jsNodeTest :site:offlinePolicyTest

# Test, build and validate the Hosting files locally
check: test build
    python3 -B tools/validate_local_runtime.py --artifact-root {{ hosting_root }}
    python3 -B tools/validate_release.py {{ hosting_root }}

# Sign in to the Firebase CLI if needed
login:
    {{ firebase_cli }} login

# Check the release, then publish only Firebase Hosting to hiragame-f25ba
deploy: check
    {{ firebase_cli }} deploy --only hosting --project hiragame-f25ba
