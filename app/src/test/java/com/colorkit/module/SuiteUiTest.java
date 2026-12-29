package com.colorkit.module;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, qualifiers="zh-rCN-w375dp-h812dp-port-mdpi")
public class SuiteUiTest {
    @Test public void applicationIdentity() {
        var context = RuntimeEnvironment.getApplication();
        assertEquals("com.colorkit.module",context.getPackageName());
        assertEquals("ColorKit",context.getApplicationInfo().loadLabel(context.getPackageManager()).toString());
        assertTrue(context.getString(R.string.module_description).startsWith("ColorKit"));
        var icon = (android.graphics.drawable.AdaptiveIconDrawable) context.getDrawable(R.mipmap.ic_launcher);
        assertEquals(0xffe6edf8,((android.graphics.drawable.ColorDrawable)icon.getBackground()).getColor());
        assertNotNull(icon.getForeground()); assertNotNull(icon.getMonochrome());
    }
    @Test public void hostVersions() {
        assertTrue(Features.compatible(Features.FILES,37,"PLK110",17017000L));
        for (long unknown : new long[]{17014001L,17014003L,17016999L,17017001L,0L})
            assertFalse(Features.compatible(Features.FILES,37,"PLK110",unknown));
        assertFalse(Features.compatible(Features.FILES,36,"PLK110",17017000L));
        assertFalse(Features.compatible(Features.FILES,38,"PLK110",17017000L));
        assertFalse(Features.main(Features.FILES,Features.FILES+":remote"));
        assertFalse(Features.enabled(java.util.Map.of(),Features.LONG_NAME));
        assertTrue(Features.compatible(Features.FILES,37,"PLK110",17014002L));
        assertFalse(Features.compatible(Features.FILES,36,"PLK110",17014002L));
        assertTrue(Features.compatible(Features.LAUNCHER,37,"PLK110",170060003L));
        assertFalse(Features.compatible(Features.LAUNCHER,37,"other",170060003L));
        assertFalse(Features.compatible(Features.LAUNCHER,37,"PLK110",170060004L));
    }
    @Test public void featureFlags() {
        assertFalse(Features.main(Features.IME, Features.IME+":other"));
        assertTrue(Features.main(Features.LAUNCHER, Features.LAUNCHER));
        assertFalse(Features.enabled(java.util.Map.of(),Features.MOTION));
        assertFalse(Features.enabled(java.util.Map.of(Features.MOTION,"true"),Features.MOTION));
        var m=java.util.Map.of(Features.PAGES,true,Features.MOTION,false);
        assertTrue(Features.enabled(m,Features.PAGES)); assertFalse(Features.enabled(m,Features.MOTION));
    }
}
