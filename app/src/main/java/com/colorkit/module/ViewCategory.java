package com.colorkit.module;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewParent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Classify by stable IDs and tile specs; never by translated labels or screen position. */
final class ViewCategory {
    private ViewCategory() {}
    static View owner(Object object) {
        Object cursor = object;
        for (int i = 0; cursor != null && i < 12; i++) {
            if (cursor instanceof View view) return view;
            if (cursor instanceof Drawable drawable) cursor = drawable.getCallback(); else return null;
        }
        return null;
    }
    static String of(View view) {
        if (view == null) return null;
        String fallback = null;
        View cursor = view;
        for (int depth=0; cursor != null && depth < 16; depth++) {
            String id = id(cursor), cls = cursor.getClass().getName();
            if (depth == 0 && (id.equals("oplus_qs_tile_icon_bg") || id.equals("indicator_view")
                || id.equals("oplus_media_cover_image") || id.equals("qs_icon"))) return null;
            switch (id) {
                case "qs_edit_button": return "edit";
                case "quicksettings_settings_button", "quicksettings_settings_button_remote", "quicksettings_settings_button_icon": return "settings";
                case "brightness_slider": return "brightness";
                case "qs_volume_slider_layout": return "volume";
                case "square_device_constraintlayout": return "device";
                case "square_entrance_constraintLayout": return "device_space";
                case "oplus_qs_three_stage_layout", "oplus_qs_three_stage_container": return "ring";
                case "oplus_qs_media_panel", "oplus_qs_media_panel_layout": return "media";
                case "detail_container": return "detail";
            }
            if (cls.contains("SquareDeviceCardView")) return "device";
            if (cls.contains("SquareEntranceCardView")) return "device_space";
            if (cls.contains("MediaDetailPanel") || cls.contains("MediaOutput")) return "media_output";
            if (cls.contains("QSDetail") || cls.contains("DetailToggleSliderLayout")) fallback = "detail";
            if (cls.contains("OplusQSResizeable") || cls.contains("OplusQSTileBaseView") || cls.contains("OplusQSHighlightTileView")) {
                String spec = spec(cursor);
                if (spec.equals("wifi")) return "wifi";
                if (spec.equals("cell") || spec.equals("internet")) return "mobile";
                if (spec.contains("ring") || spec.contains("sound") || spec.contains("three_stage")) return "ring";
                if (cursor instanceof android.view.ViewGroup group) {
                    int three = cursor.getResources().getIdentifier("oplus_qs_three_stage_layout", "id", "com.android.systemui");
                    if (three != 0 && group.findViewById(three) != null) return "ring";
                }
                if (cursor.getWidth() > cursor.getHeight()*1.3f && cursor.getHeight()>0) return "wide";
                return "tile";
            }
            ViewParent parent = cursor.getParent();
            cursor = parent instanceof View v ? v : null;
        }
        return fallback;
    }
    static String spec(View view) {
        for (String getter : new String[]{"getTileState", "getState"}) {
            try { Object state = view.getClass().getMethod(getter).invoke(view);
                if (state != null) return String.valueOf(state.getClass().getField("spec").get(state));
            } catch (ReflectiveOperationException ignored) {}
        }
        for (Class<?> type=view.getClass(); type!=null; type=type.getSuperclass()) {
            try { Field f=type.getDeclaredField("tileState"); f.setAccessible(true); Object state=f.get(view);
                if (state != null) return String.valueOf(state.getClass().getField("spec").get(state));
            } catch (ReflectiveOperationException ignored) {}
        }
        return "";
    }
    static String id(View view) {
        if (view.getId() == View.NO_ID) return "";
        try { return view.getResources().getResourceEntryName(view.getId()); }
        catch (android.content.res.Resources.NotFoundException ignored) { return ""; }
    }
}
