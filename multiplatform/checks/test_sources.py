"""为共享资源和平台边界检查保留负例，不参与 Android 单独发布。"""
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "scripts"))
from check_multiplatform_sources import (
    JVM_ROOTS, LANGUAGES, check_direct_bindings, check_direct_paths, check_jvm_inputs, check_kotlin,
    check_resources, check_shared_ui, check_ui_build, fixture_roles, jvm_directory, registered_core, signature,
    sync_inputs, tablet_labels,
)


class SharedChecksTest(unittest.TestCase):
    def test_settings_cannot_register_an_external_feature_or_repeat_a_core_module(self):
        config = (Path(__file__).resolve().parents[2] / "gradle/shared-core.settings.gradle.kts").read_text("utf8")
        errors = []
        self.assertEqual(7, len(registered_core(config, errors)))
        self.assertEqual([], errors)
        registered_core(config + config, errors)
        self.assertIn("Inconsistent shared core registration", errors)
        registered_core(config.replace('setOf(":core:models")', 'setOf(":feature:reader")'), errors)
        self.assertTrue(any("Invalid shared dependency" in message for message in errors))

    def test_samples_cannot_be_compiled_into_the_application(self):
        root = Path(__file__).resolve().parents[2]
        config = (root / "multiplatform/desktopApp/build.gradle.kts").read_text("utf8")
        errors = []
        self.assertEqual(2, len(sync_inputs(root, "tabletSamples", config, errors)))
        self.assertEqual([], errors)
        sync_inputs(root, "tabletSamples", config.replace("sourceSets.test {", "sourceSets.main {"), errors)
        self.assertIn("Tablet samples must belong to desktop tests", errors)

    def test_fixture_roles_distinguish_device_tests_and_host_tests_from_production(self):
        body = 'kotlin.srcDir(rootProject.file("checks/fixtures/reading"))'
        self.assertEqual({("reading", "test")}, fixture_roles("sourceSets.test { " + body + " }", True))
        self.assertEqual(set(), fixture_roles("sourceSets.main { " + body + " }", True))
        self.assertEqual({("reading", "androidTest")}, fixture_roles('sourceSets["androidTest"].' + body, False))
        self.assertEqual(set(), fixture_roles('sourceSets["main"].' + body, False))

    def test_each_registered_jvm_input_has_one_owner_and_no_old_copy(self):
        for (module, target, kind), names in JVM_ROOTS.items():
            owner = Path(module)
            base = owner / jvm_directory(kind) / "com/pixiv/reader" / module
            files = [base / (name + ".kt") for name in names]
            for item in files:
                with self.subTest(path=str(item)):
                    errors = []
                    check_direct_paths(owner, kind, names, files, errors)
                    self.assertEqual([], errors)
                    check_direct_paths(owner, kind, names, [p for p in files if p != item], errors)
                    self.assertIn("Missing shared JVM source", errors.pop())
                    for folder in (owner / "src" / kind / "java", Path("multiplatform") / target / "src" / kind):
                        check_direct_paths(owner, kind, names, [*files, folder / item.name], errors)
                        self.assertIn("Duplicate shared JVM source", errors.pop())
                    self.assertEqual([], errors)

    def test_shared_jvm_inputs_must_be_bound_once_in_the_right_source_set(self):
        for module, _, kind in JVM_ROOTS:
            directory = jvm_directory(kind)
            android = f'sourceSets["{kind}"].kotlin.directories.add("{directory}")'
            desktop = f'sourceSets.{kind} {{ kotlin.srcDir(rootProject.file("../{module}/{directory}")) }}'
            errors = []
            check_direct_bindings(module, kind, android, desktop, errors)
            self.assertEqual([], errors)
            for left, right in (("", desktop), (android * 2, desktop), (android, desktop * 2),
                                (android, ""), (android, desktop.replace("sourceSets.", "unused."))):
                with self.subTest(module=module, kind=kind, left=left, right=right):
                    errors = []
                    check_direct_bindings(module, kind, left, right, errors)
                    self.assertEqual(1, len(errors))

    def test_production_sync_requires_one_source_per_pattern(self):
        with tempfile.TemporaryDirectory() as temp:
            base = Path(temp) / "multiplatform"
            source = Path(temp) / "core/network/src/main/java"
            batch = '''from(rootProject.file("../core/network/src/main/java")) {
                include("**/session/Token.kt",
                    "**/model/Card.kt") }
                from(rootProject.file("../core/network/src/test/java")) { include("**/Test.kt") }'''
            token = source / "first/session/Token.kt"
            card = source / "first/model/Card.kt"
            for path in (token, card):
                path.parent.mkdir(parents=True)
                path.touch()
            errors = []
            self.assertEqual([token.resolve(), card.resolve()], check_jvm_inputs(base, batch, errors))
            self.assertEqual([], errors)
            check_jvm_inputs(base, batch + batch, errors)
            self.assertEqual(2, len(errors))
            self.assertTrue(all("duplicate production input" in e for e in errors))
            duplicate = source / "other/session/Token.kt"
            duplicate.parent.mkdir(parents=True)
            duplicate.touch()
            card.unlink()
            errors = []
            check_jvm_inputs(base, batch, errors)
            self.assertEqual(2, len(errors))
            self.assertIn("matched 2", errors[0])
            self.assertIn("matched 0", errors[1])
            errors = []
            check_jvm_inputs(base, 'from(rootProject.file("../core/data/src/main/java")) { include(patterns) }', errors)
            self.assertEqual(["Unverified JVM production source selection"], errors)

    def test_placeholder_order_and_literal_percent(self):
        self.assertEqual(signature("%1$s %2$d%%"), signature("%2$d%% %1$s"))
        self.assertNotEqual(signature("%1$s"), signature("%1$d"))
        self.assertNotEqual(signature("%2$d"), signature("%1$d"))
        self.assertNotEqual(signature("%1$d %1$d"), signature("%1$d"))

    def test_duplicate_missing_and_changed_type(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            for language in LANGUAGES:
                path = root / language
                path.mkdir()
                template = '<resources><string name="position">%1$d</string></resources>'
                if language == "values-en":
                    template = template.replace("%1$d", "%1$s")
                if language == "values-ja":
                    template = "<resources/>"
                if language == "values-zh-rTW":
                    (path / "duplicate.xml").write_text(template, "utf8")
                (path / "item.xml").write_text(template, "utf8")
            errors = []
            self.assertEqual(1, check_resources(root, errors))
            self.assertEqual(3, len(errors))
            self.assertTrue(any("changed arguments" in x for x in errors))
            self.assertTrue(any("duplicate" in x for x in errors))
            self.assertTrue(any("inconsistent resource" in x for x in errors))

    def test_tablet_translations_fixed_label_and_host_overrides(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            design = root / "design"
            for lang in LANGUAGES:
                base = root / "core/ui/src/main/res" / lang
                base.mkdir(parents=True)
                fixed = '<string name="format" translatable="false">PDF</string>' if lang == "values" else ""
                content = '<string name="name">%1$s</string>'
                (base / "strings.xml").write_text(f"<resources>{fixed}{content}</resources>", "utf8")
                host = design / lang
                host.mkdir(parents=True)
                (host / "platform.xml").write_text(f"<resources>{content}</resources>", "utf8")
                (host / "desktop.xml").write_text("<resources/>", "utf8")
            errors = []
            self.assertEqual({"format", "name"}, tablet_labels(root, design, errors))
            self.assertEqual([], errors)
            (design / "values-ja/desktop.xml").write_text(f"<resources>{content}</resources>", "utf8")
            (design / "values/platform.xml").write_text(
                '<resources><string name="name">%1$d</string></resources>', "utf8")
            (root / "core/ui/src/main/res/values-en/strings.xml").write_text("<resources/>", "utf8")
            tablet_labels(root, design, errors)
            for reason in ("wrong tablet override", "inconsistent tablet string", "changed tablet arguments"):
                self.assertTrue(any(reason in e for e in errors), reason)

    def test_tablet_source_imports_resource_aliases_and_renames(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            base = root / "multiplatform/core/components/src/commonMain/kotlin"
            base.mkdir(parents=True)
            view = base / "Card.kt"
            view.write_text("import androidx.compose.ui.res.stringResource\n"
                            "import android.app.Activity\n"
                            "val title = stringResource(UiR.string.card)\n", "utf8")
            errors = []
            self.assertEqual([view], check_shared_ui(root, set(), errors, ("components", "missing")))
            self.assertEqual(4, len(errors))
            for reason in ("platform dependency import android.app.Activity", "missing tablet string card",
                           "platform dependency import androidx.compose.ui.res", "missing shared UI sources"):
                self.assertTrue(any(reason in error for error in errors), reason)
            view.write_text("package example\nval title = stringResource(Res.string.card)\n", "utf8")
            errors = []
            self.assertEqual([view], check_shared_ui(root, {"card"}, errors, ("components",)))
            self.assertEqual([], errors)
            (base / "second").mkdir()
            (base / "second/Card.kt").write_text("package example", "utf8")
            android = root / "core/ui/src/main/java"
            android.mkdir(parents=True)
            (android / "Card.kt").write_text("package example", "utf8")
            self.assertEqual([view], check_shared_ui(root, {"card"}, errors, ("components",)))
            self.assertEqual(2, len(errors))
            self.assertIn("duplicate shared source Card.kt", errors[0])
            self.assertIn("Android shadows shared source", errors[1])

    def test_shared_views_must_respect_local_language_overrides(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            base = root / "multiplatform/core/components/src/commonMain/kotlin"
            base.mkdir(parents=True)
            view = base / "Card.kt"
            for symbol in ("stringResource as message", "getString", "*"):
                with self.subTest(symbol=symbol):
                    view.write_text("import org.jetbrains.compose.resources." + symbol, "utf8")
                    errors = []
                    check_shared_ui(root, set(), errors, ("components",))
                    self.assertEqual(1, len(errors))
                    self.assertIn("use localizedString", errors[0])
            view.write_text("import com.pixiv.reader.shared.design.localizedString as stringResource", "utf8")
            errors = []
            check_shared_ui(root, set(), errors, ("components",))
            self.assertFalse(errors)

    def test_ui_cannot_reintroduce_filtered_android_sources(self):
        for config in ('val tabletSources = mapOf()', 'tasks.register<Sync>("tabletViews")',
                       'kotlin.srcDir(tabletReader)', 'from("../app/src/main/java")',
                       'from("../../feature/search/src/main/kotlin")'):
            with self.subTest(config=config):
                errors = []
                check_ui_build(config, errors)
                self.assertEqual(1, len(errors))
        errors = []
        check_ui_build('api(project(":core:components"))', errors)
        self.assertEqual([], errors)

    def test_android_bindings_stay_out_of_common_components(self):
        for symbol in ("androidx.compose.ui.res.stringResource", "androidx.compose.ui.platform.LocalView",
                       "androidx.compose.ui.platform.LocalConfiguration", "com.pixiv.reader.core.ui.R as UiR"):
            with self.subTest(symbol=symbol):
                errors = []
                source = "import " + symbol
                check_kotlin(Path("src/androidMain/Bindings.kt"), source, errors)
                self.assertFalse(errors)
                check_kotlin(Path("src/commonMain/Card.kt"), source, errors)
                self.assertEqual(1, len(errors))
        errors = []
        check_kotlin(Path("src/commonMain/Card.kt"), "import org.jetbrains.compose.resources.stringResource\n"
                     "import com.pixiv.reader.shared.resources.Res as R", errors)
        self.assertFalse(errors)

    def test_platform_types_and_renamed_viewmodels(self):
        errors = []
        for name in ("android.content.Context", "java.io.File", "com.pixiv.api.model.Illust", "retrofit2.Retrofit"):
            check_kotlin(Path("src/commonMain/State.kt"), "import " + name, errors)
        check_kotlin(Path("src/desktopMain/State.kt"), "import java.io.File", errors)
        check_kotlin(Path("src/commonMain/New.kt"), "class State : ViewModel() { val api = pixivRepository.api }", errors)
        check_kotlin(Path("feature/a/src/androidMain/Page.kt"), "import androidx.work.WorkManager", errors)
        self.assertEqual(6, len(errors))
