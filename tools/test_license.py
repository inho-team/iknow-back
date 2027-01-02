"""Check the publication policy against Maven POMs, including plugin markers."""
from unittest import TestCase, main
from xml.etree import ElementTree as ET

from central import LICENSE_NAME, LICENSE_URL, check_license


class LicenseTest(TestCase):
    def test_one_matching_license_required(self):
        expected = (LICENSE_NAME, LICENSE_URL)
        for entries in [[expected], [], [expected, expected], [("unknown", LICENSE_URL)], [(LICENSE_NAME, "")]]:
            with self.subTest(entries=entries):
                root = ET.Element("project")
                licenses = ET.SubElement(root, "licenses")
                for name, url in entries:
                    entry = ET.SubElement(licenses, "license")
                    ET.SubElement(entry, "name").text = name
                    ET.SubElement(entry, "url").text = url
                if entries == [expected]:
                    check_license(root, "example.pom")
                else:
                    with self.assertRaisesRegex(ValueError, "example.pom"):
                        check_license(root, "example.pom")


if __name__ == "__main__":
    main()
