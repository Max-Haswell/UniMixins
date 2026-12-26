#!/usr/bin/env python3
"""Unit tests for collect_artifacts.py and check_upstream.py pure helpers.

Run from the repository root:  python3 -m unittest discover -s scripts
"""

import tempfile
import unittest
from pathlib import Path

import collect_artifacts
import check_upstream
import check_unimixins_release


class ClassifyTest(unittest.TestCase):
    def test_sources(self):
        self.assertEqual("sources",
                         collect_artifacts.classify("+unimixins-all-1.7.10-sources.jar"))

    def test_preferred_dev_jars_are_main(self):
        # Reproduces the old shell logic: -all/-compat dev jars are kept in
        # addition to their obfuscated counterparts.
        self.assertEqual("main",
                         collect_artifacts.classify("+unimixins-all-1.7.10-dev.jar"))
        self.assertEqual("main",
                         collect_artifacts.classify("+unimixins-compat-1.7.10-dev.jar"))

    def test_other_dev_jars_excluded(self):
        self.assertEqual("exclude",
                         collect_artifacts.classify("+unimixins-gtnhmixins-1.7.10-dev.jar"))
        # -compatfuture must NOT be mistaken for -compat
        self.assertEqual("exclude",
                         collect_artifacts.classify("+unimixins-compatfuture-1.7.10-dev.jar"))

    def test_common_excluded(self):
        self.assertEqual("exclude",
                         collect_artifacts.classify("+unimixins-common-1.7.10.jar"))
        self.assertEqual("exclude",
                         collect_artifacts.classify("+unimixins-common-1.7.10-dev.jar"))

    def test_regular_jars_are_main(self):
        self.assertEqual("main",
                         collect_artifacts.classify("+unimixins-mixin-1.7.10.jar"))
        self.assertEqual("main",
                         collect_artifacts.classify("+unimixins-compatfuture-1.7.10.jar"))

    def test_shadow_default_all_jars_excluded(self):
        # Shadow plugin default classifier output must never be collected
        # (it bundles the runtime classpath incl. Minecraft).
        self.assertEqual("exclude",
                         collect_artifacts.classify("+unimixins-mixin-1.7.10-all.jar"))
        # ...while the real combined jar does not end in "-all.jar".
        self.assertEqual("main",
                         collect_artifacts.classify("+unimixins-all-1.7.10.jar"))


class CollectTest(unittest.TestCase):
    def _make_jars(self, root, module_files):
        for module, names in module_files.items():
            lib = Path(root) / module / "build" / "libs"
            lib.mkdir(parents=True)
            for name in names:
                (lib / name).write_bytes(b"jar")

    def test_collect_end_to_end(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "repo"
            self._make_jars(root, {
                "module-all": ["+unimixins-all-1.7.10.jar",
                               "+unimixins-all-1.7.10-dev.jar",
                               "+unimixins-all-1.7.10-sources.jar"],
                "module-compat": ["+unimixins-compat-1.7.10.jar",
                                  "+unimixins-compat-1.7.10-dev.jar"],
                "module-gtnhmixins": ["+unimixins-gtnhmixins-1.7.10.jar",
                                      "+unimixins-gtnhmixins-1.7.10-dev.jar"],
                "module-common": ["+unimixins-common-1.7.10.jar"],
            })
            main_out = root / "ci"
            sources_out = root / "ci-sources"
            main, sources = collect_artifacts.collect(root, main_out, sources_out)
            self.assertEqual(
                ["+unimixins-all-1.7.10-dev.jar", "+unimixins-all-1.7.10.jar",
                 "+unimixins-compat-1.7.10-dev.jar", "+unimixins-compat-1.7.10.jar",
                 "+unimixins-gtnhmixins-1.7.10.jar"],
                sorted(p.name for p in main))
            self.assertEqual(["+unimixins-all-1.7.10-sources.jar"],
                             [p.name for p in sources])
            self.assertTrue((main_out / "+unimixins-all-1.7.10.jar").is_file())
            self.assertTrue((sources_out / "+unimixins-all-1.7.10-sources.jar").is_file())
            self.assertFalse((main_out / "+unimixins-common-1.7.10.jar").exists())

    def test_duplicate_names_are_rejected(self):
        with self.assertRaises(ValueError):
            collect_artifacts.select_artifacts(
                [Path("a/x.jar"), Path("b/x.jar")])


class VersionKeyTest(unittest.TestCase):
    def test_numeric_not_lexicographic(self):
        self.assertGreater(check_upstream.version_key("2.1.13"),
                           check_upstream.version_key("2.1.9"))
        self.assertGreater(check_upstream.version_key("0.5.5"),
                           check_upstream.version_key("0.5.0"))

    def test_strips_v_and_prefix(self):
        self.assertEqual(check_upstream.version_key("v0.2.2"),
                         check_upstream.version_key("0.2.2"))
        self.assertEqual(check_upstream.version_key("releases/0.8.7"),
                         check_upstream.version_key("0.8.7"))

    def test_is_probably_a_version(self):
        self.assertTrue(check_upstream.isProbablyAVersion("1.2.3"))
        self.assertTrue(check_upstream.isProbablyAVersion("v0.2.2"))
        self.assertTrue(check_upstream.isProbablyAVersion("releases/0.8.7"))
        self.assertFalse(check_upstream.isProbablyAVersion("some-branch"))


class PropertyParsingTest(unittest.TestCase):
    def test_property_parsing(self):
        text = "# comment\nkey=value=with=equals\n other = spaced \n! another comment\n"
        self.assertEqual("value=with=equals", check_upstream.property(text, "key"))
        self.assertEqual("spaced", check_upstream.property(text, "other"))

    def test_missing_property_raises_clear_error(self):
        with self.assertRaises(ValueError) as cm:
            check_upstream.property("a=1\n", "missingKey")
        self.assertIn("missingKey", str(cm.exception))

    def test_strip_build_identifiers(self):
        self.assertEqual("0.15.6",
                         check_upstream.stripBuildIdentifiers("0.15.6+mixin.0.8.7"))


class UnimixinsReleaseTest(unittest.TestCase):
    def test_normalize_version(self):
        self.assertEqual("0.3.2", check_unimixins_release.normalize_version("0.3.2"))
        self.assertEqual("0.3.2", check_unimixins_release.normalize_version("v0.3.2"))
        self.assertEqual("0.3.2", check_unimixins_release.normalize_version("releases/0.3.2"))

    def test_latest_tag_picks_numerically_greatest(self):
        # 0.3.10 > 0.3.2 numerically, although not lexicographically
        tags = ["0.3.1", "0.3.10", "0.3.2", "some-branch"]
        self.assertEqual("0.3.10", check_unimixins_release.latest_tag_name(tags))

    def test_is_newer(self):
        self.assertTrue(check_unimixins_release.is_newer("0.3.3", "0.3.2"))
        self.assertTrue(check_unimixins_release.is_newer("0.4.0", "0.3.2"))
        self.assertFalse(check_unimixins_release.is_newer("0.3.2", "0.3.2"))
        self.assertFalse(check_unimixins_release.is_newer("0.3.1", "0.3.2"))

    def test_read_current_version_skips_comments(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "upstream-version.txt"
            path.write_text("# comment\n\n0.3.2\n", encoding="utf-8")
            self.assertEqual("0.3.2",
                             check_unimixins_release.read_current_version(path))


if __name__ == "__main__":
    unittest.main()
