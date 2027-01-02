import contextlib
import io
import tempfile
import unittest
import zipfile
from pathlib import Path

import check_artifacts


def class_bytes(major):
    return b"\xca\xfe\xba\xbe" + b"\x00\x00" + major.to_bytes(2, "big") + b"\x00" * 16


class ArtifactCheckTest(unittest.TestCase):
    def make_jar(self, root, name="+unimixins-all-test.jar", major=52):
        path = Path(root) / name
        with zipfile.ZipFile(path, "w") as jar:
            jar.writestr("example/Test.class", class_bytes(major))
        return path

    def test_accepts_java8(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.make_jar(tmp, major=52)
            with contextlib.redirect_stdout(io.StringIO()):
                check_artifacts.check_directory(tmp, 52)

    def test_rejects_newer_class_with_name(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.make_jar(tmp, major=71)
            with contextlib.redirect_stdout(io.StringIO()):
                with self.assertRaisesRegex(ValueError, "example/Test.class"):
                    check_artifacts.check_directory(tmp, 52)

    def test_java27_combined_jar_must_contain_major71(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.make_jar(tmp, major=52)
            with contextlib.redirect_stdout(io.StringIO()):
                with self.assertRaisesRegex(ValueError, "required major 71"):
                    check_artifacts.check_directory(tmp, 71, require_major=71)

    def test_accepts_java27_combined_jar(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.make_jar(tmp, major=71)
            with contextlib.redirect_stdout(io.StringIO()):
                check_artifacts.check_directory(tmp, 71, require_major=71)


if __name__ == "__main__":
    unittest.main()
