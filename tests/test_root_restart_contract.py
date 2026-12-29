"""Root 授权边界的源码回归：不允许从应用或 hook 绕过 su。"""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app/src/main/java/com/colorkit/module'


class RootRestartContract(unittest.TestCase):
    def test_no_restart_broadcast_bypass(self):
        activity = (JAVA / 'SettingsActivity.java').read_text(encoding='utf-8')
        module = (JAVA / 'RadiusModule.java').read_text(encoding='utf-8')
        self.assertNotIn('"com.colorkit.module.APPLY"', activity,
                         'Root 失败后仍能发广播绕过授权重启')
        self.assertNotIn('RESTART_ACTION', module, 'SystemUI 内仍保留无 Root 自杀入口')
        self.assertNotIn('android.os.Process.killProcess', module)


if __name__ == '__main__':
    unittest.main()
