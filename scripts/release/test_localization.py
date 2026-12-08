"""Release-language contract, independent of the Android runtime or signing secrets."""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'fcitx5-android/app/src/main/res'


def strings(folder):
    nodes = ET.parse(RES / folder / 'strings.xml').getroot().findall('string')
    names = [n.attrib['name'] for n in nodes]
    if len(names) != len(set(names)):
        raise AssertionError(f'Duplicate string in {folder}')
    return {n.attrib['name']: n for n in nodes}


class ReleaseLanguageTest(unittest.TestCase):
    def test_supported_locales_are_explicit(self):
        config = (ROOT / 'fcitx5-android/app/build.gradle.kts').read_text(encoding='utf-8')
        self.assertIn('resourceConfigurations += listOf("en", "zh-rCN")', config)
        locale_config = ET.parse(RES / 'xml/locales_config.xml').getroot()
        self.assertEqual(['en-US', 'zh-CN'], [n.get('{http://schemas.android.com/apk/res/android}name') for n in locale_config])
        self.assertNotIn('disable += "MissingTranslation"', config)

    def test_simplified_chinese_is_complete(self):
        english, chinese = strings('values'), strings('values-zh-rCN')
        missing = [name for name, node in english.items()
                   if node.get('translatable') != 'false' and name not in chinese]
        self.assertEqual([], missing)

    def test_default_strings_are_english(self):
        mixed = [name for name, node in strings('values').items()
                 if re.search(r'[\u4e00-\u9fff]', ''.join(node.itertext()))]
        self.assertEqual([], mixed)

    def test_format_arguments_match(self):
        english, chinese = strings('values'), strings('values-zh-rCN')
        def placeholders(node):
            return sorted(re.findall(r'%(?:\d+\$)?[sdfoxegbc]', ''.join(node.itertext()), re.I))
        for name in english.keys() & chinese.keys():
            with self.subTest(name=name):
                self.assertEqual(placeholders(english[name]), placeholders(chinese[name]))

    def test_privacy_discloses_network_features(self):
        for folder, required, obsolete in [
            ('values', ['microphone', 'iFLYTEK', 'account identifier', 'KEMI Store'], 'does not require network'),
            ('values-zh-rCN', ['麦克风', '讯飞', '账号标识', 'KEMI商城'], '不要求联网'),
        ]:
            text = ''.join(strings(folder)['commercial_privacy_policy_body'].itertext())
            self.assertNotIn(obsolete, text)
            for phrase in required:
                self.assertIn(phrase, text)


if __name__ == '__main__':
    unittest.main()
