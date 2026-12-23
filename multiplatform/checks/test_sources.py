"""为共享资源和平台边界检查保留负例，不参与 Android 单独发布。"""
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "scripts"))
from check_multiplatform_sources import LANGUAGES, check_kotlin, check_resources, check_tablet_sources, signature, tablet_labels


class SharedChecksTest(unittest.TestCase):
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
            base = root / "core/ui/src/main/java"
            base.mkdir(parents=True)
            view = base / "Card.kt"
            view.write_text("import androidx.compose.ui.res.stringResource\n"
                            "import android.app.Activity\n"
                            "val title = stringResource(UiR.string.card)\n", "utf8")
            config = ('val tabletSources = mapOf(\n'
                      '    "core/ui" to listOf("Card", "Card", "Missing"),\n'
                      ')\n"import androidx.compose.ui.res.stringResource" -> "import replacement"\n')
            errors = []
            self.assertEqual([view], check_tablet_sources(root, config, set(), errors))
            self.assertEqual(4, len(errors))
            for reason in ("unmapped tablet import android.app.Activity", "missing tablet string card",
                           "duplicate tablet source Card.kt", "expected one Missing.kt"):
                self.assertTrue(any(reason in error for error in errors), reason)
            view.write_text("val title = stringResource(UiR.string.card)\n", "utf8")
            config = config.replace('"Card", "Card", "Missing"', '"Card"')
            errors = []
            self.assertEqual([view], check_tablet_sources(root, config, {"card"}, errors))
            self.assertEqual([], errors)
            (base / "second").mkdir()
            (base / "second/Card.kt").touch()
            self.assertFalse(check_tablet_sources(root, config, {"card"}, errors))
            self.assertIn("expected one Card.kt, found 2", errors[0])

    def test_platform_types_and_renamed_viewmodels(self):
        errors = []
        for name in ("android.content.Context", "java.io.File", "com.pixiv.api.model.Illust", "retrofit2.Retrofit"):
            check_kotlin(Path("src/commonMain/State.kt"), "import " + name, errors)
        check_kotlin(Path("src/desktopMain/State.kt"), "import java.io.File", errors)
        check_kotlin(Path("src/commonMain/New.kt"), "class State : ViewModel() { val api = pixivRepository.api }", errors)
        check_kotlin(Path("feature/a/src/androidMain/Page.kt"), "import androidx.work.WorkManager", errors)
        self.assertEqual(6, len(errors))
