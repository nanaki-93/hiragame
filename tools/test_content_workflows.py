"""Static checks for content and in-job deployment gates (no CI YAML dependency)."""

import json
import re
import unittest
from pathlib import Path


WORKFLOW = Path(__file__).resolve().parent.parent / ".github/workflows/content-check.yml"
DEPLOY_WORKFLOW = WORKFLOW.with_name("firebase-deploy.yml")
EXPECTED_RUNS = ['cmp backend/migration/question.csv content-source/legacy/question.csv', 'python3 tools/convert_legacy_content.py --input content-source/legacy/question.csv --topic-map content-source/topic-map.json --output content-source/drafts/legacy', "python3 -m unittest discover -s tools -p 'test_*.py'", 'python3 tools/validate_content.py site/src/jsMain/resources/public/content --review-root content-source/review-notes', 'python3 tools/validate_mockups.py .mockups --stage complete', './gradlew :shared:jsNodeTest :site:jsNodeTest :site:offlinePolicyTest', './gradlew :site:reorganizeOutput', 'python3 tools/validate_local_runtime.py --artifact-root site/build/dist/js/productionExecutable/public', 'python3 tools/validate_release.py site/build/dist/js/productionExecutable/public']
EXPECTED_ACTIONS = [
    "actions/checkout@v5",
    "actions/setup-python@v5",
    "actions/setup-java@v5",
    "gradle/actions/setup-gradle@v5",
]


class ContentWorkflowTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = WORKFLOW.read_text(encoding="utf-8")
        cls.lines = [line for line in cls.source.splitlines()
                     if line.strip() and not line.lstrip().startswith("#")]

    def test_unrestricted_push_and_pull_request(self):
        self.assertIn("on: [push, pull_request]", self.lines)
        self.assertEqual([line for line in self.lines if line.startswith("on:")],
                         ["on: [push, pull_request]"])
        self.assertNotRegex(self.source, r"(?m)^\s*(?:paths|paths-ignore|branches|branches-ignore|pull_request_target):")
        self.assertIn("  contents: read", self.lines)
        self.assertEqual([line for line in self.lines if re.fullmatch(r"  \w+:\s*", line)],
                         ["  content:"])
        self.assertIn("    runs-on: ubuntu-latest", self.lines)

    def test_python_java_and_gradle_managed_node(self):
        actions = [line.strip().removeprefix("uses: ") for line in self.lines
                   if line.strip().startswith("uses: ")]
        self.assertEqual(actions, EXPECTED_ACTIONS)
        self.assertIn("          python-version: '3.11'", self.lines)
        self.assertIn("          distribution: temurin", self.lines)
        self.assertIn("          java-version: '21'", self.lines)
        # Gradle configures Node for both modules, not a browser or external service.
        for module in ("shared", "site"):
            build = WORKFLOW.parents[2] / module / "build.gradle.kts"
            self.assertRegex(build.read_text(encoding="utf-8"), r"nodejs(?:\(\)|\s*\{)")

    def test_all_checks_run_in_order_with_fail_closed_shell_steps(self):
        runs = [line.strip().removeprefix("run: ") for line in self.lines
                if line.strip().startswith("run:")]
        self.assertEqual(runs, EXPECTED_RUNS)
        # Reject conditional/permissive YAML and shell escapes that could bypass a failure.
        self.assertNotRegex(self.source, r"(?m)^\s*(?:if|continue-on-error|needs|strategy|working-directory):")
        self.assertNotRegex("\n".join(self.lines), r"(?i)\b(?:secrets|firebase|deploy|setup-node|docker|browser)\b")
        for run in runs:
            self.assertNotRegex(run, r"\|\||&&|;|\$\{|\$\(|`|\n")


class FirebaseDeployWorkflowTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = DEPLOY_WORKFLOW.read_text(encoding="utf-8")
        # All assertions below operate on the existing deploy job, not a separate job
        # that could run asynchronously or be skipped by the deploy job.
        cls.job = cls.source.split("jobs:\n  deploy:\n", 1)[1]
        cls.steps = re.split(r"(?m)^      - name: ", cls.job)[1:]

    def test_push_paths_cover_content_tools_sources_and_workflows(self):
        trigger = self.source.split("jobs:\n", 1)[0]
        self.assertIn("on:\n  push:\n    branches:\n      - main\n    paths:\n", trigger)
        paths = re.findall(r"(?m)^      - '([^']+)'$", trigger)
        self.assertEqual(set(paths), {
            "site/**", "shared/**", "tools/**", "content-source/**",
            "backend/migration/question.csv", "gradle/**", "gradlew", "gradle.properties", "build.gradle.kts",
            "settings.gradle.kts", ".github/workflows/firebase-deploy.yml",
            ".github/workflows/content-check.yml", "firebase.json", ".mockups/design-system/tokens.css",
        })
        self.assertEqual(len(paths), len(set(paths)))
        self.assertNotRegex(trigger, r"(?m)^\s*(?:paths-ignore|branches-ignore):")

    def test_gates_run_in_deploy_job_before_deployment(self):
        names = [step.splitlines()[0] for step in self.steps]
        self.assertEqual(names, ['Checkout code', 'Make gradlew executable', 'Set up Python 3.11', 'Set up JDK 21', 'Setup Gradle', 'Verify preserved CSV bytes', 'Verify deterministic legacy drafts', 'Test all Python tooling', 'Validate reviewed canonical content', 'Validate selected mock artifacts', 'Test Kotlin and offline policy on Node', 'Assemble production hosting tree', 'Validate local runtime artifact', 'Validate offline release', 'Deploy to Firebase'])
        self.assertIn("uses: actions/setup-python@v5", self.steps[2])
        self.assertIn("python-version: '3.11'", self.steps[2])
        self.assertIn("uses: actions/setup-java@v5", self.steps[3])
        self.assertIn("java-version: '21'", self.steps[3])
        self.assertIn("uses: gradle/actions/setup-gradle@v5", self.steps[4])
        for step, command in zip(self.steps[5:-1], EXPECTED_RUNS):
            self.assertEqual(re.findall(r"(?m)^        run: (.+)$", step), [command])
        self.assertIn("uses: FirebaseExtended/action-hosting-deploy@v0", self.steps[-1])
        self.assertIn("repoToken: '${{ secrets.GITHUB_TOKEN }}'", self.steps[-1])
        self.assertIn("firebaseServiceAccount: '${{ secrets.FIREBASE_TOKEN }}'", self.steps[-1])
        self.assertIn("channelId: live", self.steps[-1])
        project = json.loads((WORKFLOW.parents[2] / ".firebaserc").read_text(encoding="utf-8"))["projects"]["default"]
        self.assertEqual("hiragame-f25ba", project)
        self.assertEqual(re.findall(r"(?m)^          projectId: (.+)$", self.steps[-1]), [project])

    def test_local_deploy_checks_release_and_only_publishes_the_same_hosting_project(self):
        root = WORKFLOW.parents[2]
        project = json.loads((root / ".firebaserc").read_text(encoding="utf-8"))["projects"]["default"]
        recipes = (root / "justfile").read_text(encoding="utf-8")
        self.assertIn("check: test build", recipes)
        self.assertIn("deploy: check\n    {{ firebase_cli }} deploy --only hosting --project " + project + "\n", recipes)

    def test_no_permissive_gates_or_shell_failure_masking(self):
        self.assertNotRegex(self.job, r"(?m)^\s*(?:if|continue-on-error|needs|strategy):")
        self.assertNotRegex(self.job, r"(?m)^\s*(?:run|shell):\s*[|>]\s*$")
        runs = re.findall(r"(?m)^        run: (.+)$", self.job)
        self.assertEqual(runs, ["chmod +x ./gradlew", *EXPECTED_RUNS])
        for run in runs:
            self.assertNotRegex(run, r"\|\||&&|;|\$\{|\$\(|`")
        self.assertNotRegex(self.job, r"(?m)^\s*continue-on-error\s*:")
        # Production assembly depends on distribution, not aggregate build/browser tests.
        site_build = (WORKFLOW.parents[2] / "site/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('dependsOn("jsBrowserDistribution")', site_build)
        self.assertNotRegex(site_build, r'(?i)dependsOn\([^)]*browserTest')


if __name__ == "__main__":
    unittest.main()
