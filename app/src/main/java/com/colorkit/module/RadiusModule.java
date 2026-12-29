package com.colorkit.module;

import android.content.res.Resources;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.util.Log;
import android.view.View;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface.ExceptionMode;

/** Hooks only SystemUI QS resource pools, selected dimensions and QS sliders. */
public final class RadiusModule extends XposedModule {
    private static final String TAG = "ColorOSRadius";
    private static final String TARGET = "com.android.systemui";
    private static final String BASE = "com.oplus.systemui.qs.base.res.";
    private final Set<String> logged = ConcurrentHashMap.newKeySet();
    private final Map<Integer, String> dimensions = new ConcurrentHashMap<>();
    private Constructor<?> outlineConstructor;
    private final Map<String, Object> outlineCache = new ConcurrentHashMap<>();
    private final Map<Object, java.lang.ref.WeakReference<View>> drawableOwners = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Object, Object> lastDrawOutline = Collections.synchronizedMap(new WeakHashMap<>());
    private String processName;
    private SidebarGestureHook sideBar;
    private DesktopGestureHook desktop;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param.getProcessName();
        info("loaded process=" + processName + " framework=" + getFrameworkName() + " API=" + getApiVersion());
    }
    @Override public void onPackageReady(PackageReadyParam param) {
        String owner = param.getPackageName();
        if (Features.main(owner, processName)) {
            try {
                switch (owner) {
                    case Features.LAUNCHER -> {
                        var options = getRemotePreferences(Features.GROUP).getAll();
                        boolean pages = Features.enabled(options, Features.PAGES);
                        boolean motion = Features.enabled(options, Features.MOTION);
                        if (pages || motion) new dev.local.folderpaging.Entry(this, pages, motion).installFor(param);
                    }
                    case Features.FILES -> {
                        if (Features.enabled(getRemotePreferences(Features.GROUP).getAll(), Features.LONG_NAME))
                            new dev.local.savenamecompat.Entry(this).installFor(param);
                    }
                    case Features.IME -> new local.kwikpaste.sogou.ModuleEntry(this).installFor(param);
                }
            } catch (RuntimeException | LinkageError failure) {
                log(Log.WARN, TAG, "跳过不兼容的功能：" + owner + " / " + failure.getClass().getSimpleName());
            }
        }
        // 桌面可同时需要文件夹和手势，不能在第一个功能安装后返回。
        if (Features.FILES.equals(owner) || Features.IME.equals(owner)) return;
        if (SidebarPanelSideHook.PACKAGE.equals(owner)) {
            if ((owner + ":ui").equals(processName)) {
                try { installPanelSide(param.getClassLoader()); }
                catch (Throwable error) { log(Log.WARN, TAG, "sb-side: unsupported sidebar build; stock retained", error); }
            }
            return;
        }
        if ("com.android.launcher".equals(owner) || "com.coloros.assistantscreen".equals(owner)) {
            try { installDesktopGestures(param.getClassLoader(), "com.android.launcher".equals(owner)); }
            catch (Throwable error) { log(Log.WARN, TAG, "desktop adapter unavailable; stock retained", error); }
            return; // Never install QS/radius or a second recognizer in these processes.
        }
        if (!TARGET.equals(param.getPackageName())) return;
        info("package ready=" + param.getPackageName());
        ClassLoader loader = param.getClassLoader();
        try { installSideBar(loader); }
        catch (Throwable error) { log(Log.WARN, TAG, "sidebar replacement unavailable; stock retained", error); }
        try {
            Class<?> outline = loader.loadClass("com.oplusos.systemui.common.outline.RoundRectOutlineProvider");
            outlineConstructor = outline.getDeclaredConstructor(float.class, Float.class);
            outlineConstructor.setAccessible(true);
            installPool(loader, "SepQSResPool");
            installPool(loader, "StdQSResPool");
            installPool(loader, "BaseQSResPool");
            installDimensions();
            installSlider(loader);
            installSliderBlur(loader);
            installQuickEntrance(loader);
            installDeviceCards(loader);
            installOwnedGeometry(loader);
            installStrokeGeometry(loader);
            installStrokeClamp(loader);
            installMediaLightGeometry(loader);
            info("installation complete enabled=" + preferences().getBoolean("enabled", false));
        } catch (Throwable error) { log(Log.ERROR, TAG, "installation failed; stock behavior retained", error); }
    }
    private void installPanelSide(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> handler = loader.loadClass("com.oplus.smartsidebar.panelview.edgepanel.data.viewdatahandlers."
            + "ViewDataHandlerImpl$mSideBarUiServiceHandler$2$1");
        Class<?> panel = loader.loadClass("com.oplus.smartsidebar.panelview.edgepanel.PanelMainView");
        Class<?> state = loader.loadClass(panel.getName() + "$State");
        Method receive = handler.getDeclaredMethod("toShowSideBar", android.os.Bundle.class);
        SidebarPanelBindings bindings = SidebarPanelBindings.resolve(panel, state, android.os.Build.VERSION.INCREMENTAL);
        Method layout = bindings.layout(), change = bindings.change();
        Object hidden = state.getField("FLOAT_BAR_SHOWING").get(null);
        java.util.function.Consumer<Object> afterUpdate = bindings.renamed() ? inlinedPanelSideEffects(loader) : null;
        SidebarPanelSideHook sides = new SidebarPanelSideHook(bindings.getSide(), bindings.setSide(), afterUpdate, this::info);

        // Install the consumer and cleanup before accepting any marked requests.
        for (Method target : new Method[]{change, layout, receive}) deoptimize(target);
        hook(change).setId("colorkit-panel-side-reset").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            if (chain.getArg(0) == hidden && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                try { sides.restore(chain.getThisObject()); }
                catch (Throwable error) { info("sb-side: restore failed " + error); }
            }
            return result;
        });
        hook(layout).setId("colorkit-panel-side-layout").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                try { sides.apply(chain.getThisObject(), (android.graphics.Rect) chain.getArg(0)); }
                catch (Throwable error) { info("sb-side: layout unavailable " + error); }
            }
            return chain.proceed();
        });
        hook(receive).setId("colorkit-panel-side-request").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            try { sides.capture((android.os.Bundle) chain.getArg(0)); }
            catch (Throwable error) { info("sb-side: request ignored " + error); }
            return chain.proceed();
        });
        info("sb-side: request and panel layout hooks installed layout=" + layout.getName()
            + " state=" + change.getName());
    }

    private java.util.function.Consumer<Object> inlinedPanelSideEffects(ClassLoader loader)
            throws ReflectiveOperationException {
        // SmartSideBar 17.13.0 inlines the old updater: side write, OEM bar-theme refresh, requestLayout.
        // Probe its theme notifier before enabling the hooks. Do not touch the actual float handle.
        Class<?> helper = loader.loadClass("com.coloros.edgepanel.helpers.SystemBarAttributesHelper");
        Field companion = helper.getField("Companion");
        Method changed = companion.getType().getMethod("onSidebarSideChanged");
        return panel -> {
            try { changed.invoke(companion.get(null)); }
            catch (ReflectiveOperationException | LinkageError error) { info("sb-side: theme refresh failed " + error); }
            finally { ((android.view.View) panel).requestLayout(); }
        };
    }
    /** Donor-compatible OEM-first recognition, then CANCEL handoff on the gesture Looper. */
    private void installSideBar(ClassLoader loader) throws Exception {
        Class<?> detector = loader.loadClass("com.oplus.systemui.navigationbar.gesture.sidegesture.SideGestureDetector");
        Method onMotion = null;
        for (Method candidate : detector.getDeclaredMethods()) {
            if (!candidate.getName().equals("onMotionEventImpl")) continue;
            Class<?>[] args = candidate.getParameterTypes();
            if (Arrays.equals(args, new Class<?>[]{android.view.MotionEvent.class, Map.class})
                || Arrays.equals(args, new Class<?>[]{android.view.MotionEvent.class})) {
                if (onMotion != null) throw new NoSuchMethodException("Ambiguous OEM gesture entry");
                onMotion = candidate;
            }
        }
        if (onMotion == null) throw new NoSuchMethodException("onMotionEventImpl(MotionEvent[, Map])");
        sideBar = new SidebarGestureHook(preferences(), detector, onMotion, message -> info(message));
        try {
            Field hoverField = SidebarGestureHook.field(detector, "mHoverDetector");
            Class<?> hover = hoverField.getType();
            Method detect = hover.getDeclaredMethod("detectSideBarHover", int.class, android.view.MotionEvent.class, int.class);
            Method reset = hover.getDeclaredMethod("resetState");
            reset.setAccessible(true);
            hook(detect).setId("sidebar-replacement-native-hover").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (sideBar.suppressNativeHover()) {
                    reset.invoke(chain.getThisObject());
                    return null;
                }
                return chain.proceed();
            });
            deoptimize(detect);
            info("sb2: native hover arbitration installed");
        } catch (NoSuchFieldException | NoSuchMethodException absent) {
            info("sb2: OEM native hover path absent; gesture entry only");
        }
        hook(onMotion).setId("sidebar-replacement").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            SidebarGestureHook.Session session;
            android.view.MotionEvent event;
            try {
                event = (android.view.MotionEvent) chain.getArg(0);
                session = sideBar.session(chain.getThisObject());
            } catch (Throwable error) {
                once("sb2-session-error", "sb2: session unavailable " + error);
                return chain.proceed();
            }
            SidebarGestureHook.Session previous = sideBar.enter(session);
            try {
                if (sideBar.beforeMotion(session, event)) return null;
                Object result = chain.proceed(); // OEM updates mAllowGesture/mThresholdCrossed first.
                try { sideBar.afterMotion(session, event, chain.getArgs().toArray()); }
                catch (Throwable error) { info("sb2: observe failed " + error); }
                return result;
            } finally { sideBar.leave(previous); }
        });
        deoptimize(onMotion);
        info("sb2: replacement installed onMotionEventImpl params=" + onMotion.getParameterCount());
    }

    /** App-side exclusion adapter only; the SystemUI recognizer remains the sole gesture owner. */
    @SuppressWarnings("unchecked")
    private void installDesktopGestures(ClassLoader loader, boolean launcher) throws Exception {
        if (desktop != null) return;
        Method rootUpdate = null;
        if (launcher) {
            Class<?> root = loader.loadClass("com.android.launcher3.OplusLauncherRootView");
            if (!View.class.isAssignableFrom(root)) throw new ClassNotFoundException("Launcher root is not a View");
            rootUpdate = root.getDeclaredMethod("updateSystemGestureExclusionRects");
            if (rootUpdate.getReturnType() != void.class) throw new NoSuchMethodException("Unexpected exclusion updater");
        }
        final DesktopGestureHook adapter = new DesktopGestureHook(preferences(), launcher, message -> info(message));
        Method setter = View.class.getDeclaredMethod("setSystemGestureExclusionRects", List.class);
        hook(setter).setId("desktop-gesture-exclusions").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            List<android.graphics.Rect> replacement = null;
            try {
                View view = (View) chain.getThisObject();
                if (adapter.accepts(view)) replacement = adapter.rewrite(view,
                    (List<android.graphics.Rect>) chain.getArg(0));
            } catch (Throwable error) { once("desktop-rewrite", "desktop: rewrite failed; stock retained " + error); }
            return replacement == null ? chain.proceed() : chain.proceed(new Object[]{replacement});
        });
        deoptimize(setter);
        for (Method method : View.class.getDeclaredMethods()) {
            boolean attached = method.getName().equals("dispatchAttachedToWindow");
            boolean detached = method.getName().equals("dispatchDetachedFromWindow");
            if (!attached && !detached) continue;
            final boolean attaching = attached;
            hook(method).setId("desktop-lifecycle-" + method.toGenericString())
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    try {
                        View view = (View) chain.getThisObject();
                        if (adapter.accepts(view)) {
                            if (attaching) adapter.attached(view); else adapter.detached(view);
                        }
                    } catch (Throwable error) { once("desktop-lifecycle", "desktop: lifecycle failed " + error); }
                    return result;
                });
            deoptimize(method);
        }
        if (rootUpdate != null) deoptimize(rootUpdate);
        desktop = adapter;
        info("desktop: adapter installed owner=" + (launcher ? "launcher" : "shelf") + " default=off");
    }

    private SharedPreferences preferences() { return getRemotePreferences("radius"); }
    private boolean enabled() { return preferences().getBoolean("enabled", false); }
    /** Stock media panel radius in px, captured before any override was applied. */
    private volatile float stockMediaRadius = -1f;
    /**
     * A notification row is only ~58dp tall, so its 16dp corner reads as roughly a third of the
     * short edge. A fixed 16dp on a 147dp media card looks square; follow that ratio instead.
     */
    private static final float NOTIFICATION_RATIO = 0.47f;
    /** Keep big square cards from turning into blobs; the notification strip itself is only ~90px. */
    private static final float NOTIFICATION_MAX_RADIUS = 120f;
    private final Map<String, Float> categoryShortEdge = new ConcurrentHashMap<>();
    private float radius(String group, float density) {
        SharedPreferences preferences = preferences();
        int stored = ShapeSettings.stored(preferences, group);
        if (stored == ShapeSettings.FOLLOW_NOTIFICATION) return notificationRadius(referenceShortEdge(group));
        if (stored == ShapeSettings.FOLLOW_MEDIA) return followMedia(density);
        return ShapeSettings.radius(preferences, group) * density;
    }
    private float notificationRadius(float shortEdge) {
        return Math.min(Math.min(shortEdge * NOTIFICATION_RATIO, NOTIFICATION_MAX_RADIUS), shortEdge / 2.0f);
    }
    /** Last measured short edge per category, so view-less hooks still match the drawn cards. */
    private float referenceShortEdge(String group) {
        Float cached = categoryShortEdge.get(group == null ? "" : group);
        if (cached != null && cached > 0) return cached;
        return switch (group == null ? "" : group) {
            case "media", "media_output", "detail" -> 483f;
            default -> 217f;
        };
    }
    /** Size-aware variant for hooks that know the host view. */
    private float radiusFor(String group, View view) {
        if (ShapeSettings.stored(preferences(), group) == ShapeSettings.FOLLOW_NOTIFICATION) {
            if (view != null && view.getWidth() > 0 && view.getHeight() > 0) {
                return notificationRadius(Math.min(view.getWidth(), view.getHeight()));
            }
            return notificationRadius(referenceShortEdge(group));
        }
        return radius(group, density());
    }
    private float followMedia(float density) {
        float stock = stockMediaRadius;
        if (stock > 0) return stock;
        // Not captured yet: fall back to the media category so nothing is left at zero.
        return ShapeSettings.radius(preferences(), "media") * density;
    }
    private Float weight() { return CurvePolicy.pathWeight(preferences().getInt("curve", 0)); }
    /**
     * 目标进程自己的密度。`Resources.getSystem()` 给的是物理密度，用户改过「显示大小」时
     * 会和 SystemUI 实际用的 override 密度差几个百分点，dp 值就会画大一圈。
     */
    private volatile float targetDensity = 0f;
    private float density() {
        float captured = targetDensity;
        return captured > 0 ? captured : Resources.getSystem().getDisplayMetrics().density;
    }
    private Object outline(String group) throws ReflectiveOperationException {
        return outlineAt(radius(group, density()), weight());
    }
    private Object outlineAt(float radius, Float weight) throws ReflectiveOperationException {
        String key = radius + ":" + weight;
        Object result = outlineCache.get(key);
        if (result == null) { result = outlineConstructor.newInstance(radius, weight); outlineCache.put(key, result); }
        return result;
    }
    /** Media panel corner keeps roughly a fifth of its short edge; match that ratio on small icon buttons. */
    private static final float ICON_RATIO = 0.42f;
    private boolean isIconGroup(String group) {
        return "edit".equals(group) || "settings".equals(group);
    }
    /**
     * Radius actually usable by this view. A rounded rect whose radius exceeds half the short edge
     * degenerates into a circle, so a small icon following the media radius has to scale by size.
     */
    private float effectiveRadius(String group, View view) {
        float density = view == null ? density() : view.getResources().getDisplayMetrics().density;
        float wanted = radiusFor(group, view);
        if (view == null || view.getWidth() <= 0 || view.getHeight() <= 0) return wanted;
        float shortEdge = Math.min(view.getWidth(), view.getHeight());
        categoryShortEdge.put(group, shortEdge);
        if (isIconGroup(group) && ShapeSettings.followsStock(ShapeSettings.stored(preferences(), group))) {
            return Math.min(wanted, shortEdge * ICON_RATIO);
        }
        return Math.min(wanted, shortEdge / 2.0f);
    }
    private void installPool(ClassLoader loader, String simple) throws Throwable {
        Class<?> pool = loader.loadClass(BASE + simple);
        for (Method method : pool.getDeclaredMethods()) {
            String name = method.getName();
            if (method.getParameterCount() != 1 || !name.startsWith("update") || !name.endsWith("Outline")) continue;
            String group = name.contains("Media") ? "media" : name.contains("Detail") ? "detail" : "tile";
            hook(method).setId("pool-" + simple + "-" + name).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (!enabled()) return chain.proceed();
                once(simple + "." + name, "apply pool=" + simple + "." + name + " radius=" + radius(group, density()));
                return chain.proceed(new Object[]{outline(group)});
            });
            info("hooked " + simple + "." + name);
        }
        // Separated small tiles default to a singleton oval and may never call updateTileOutline.
        // Seed the initial flows after <clinit>, before consumers subscribe.
        try {
            hookClassInitializer(pool).setId("init-" + simple).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                if (enabled()) seedPool(pool);
                return result;
            });
        } catch (Throwable error) { info("initializer already available " + simple); }
        Class.forName(pool.getName(), true, loader);
        if (enabled()) seedPool(pool);
    }
    private void seedPool(Class<?> pool) {
        for (Method method : pool.getDeclaredMethods()) {
            String name = method.getName();
            if (method.getParameterCount() != 1 || !name.startsWith("update") || !name.endsWith("Outline")) continue;
            String group = name.contains("Media") ? "media" : name.contains("Detail") ? "detail" : "tile";
            try {
                method.setAccessible(true);
                Object owner = Modifier.isStatic(method.getModifiers()) ? null : pool.getDeclaredField("INSTANCE").get(null);
                method.invoke(owner, outline(group));
            } catch (Throwable e) { log(Log.WARN, TAG, "seed skipped " + pool.getSimpleName() + "." + name, e); }
        }
    }
    private void installDimensions() throws Throwable {
        for (String name : new String[]{"getDimension", "getDimensionPixelSize", "getDimensionPixelOffset"}) {
            Method method = Resources.class.getDeclaredMethod(name, int.class);
            hook(method).setId("dimension-" + name).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object original = chain.proceed();
                Resources resources = (Resources) chain.getThisObject();
                targetDensity = resources.getDisplayMetrics().density;
                int id = (Integer) chain.getArg(0);
                String group = dimensions.get(id);
                String entry = null;
                if (group == null) {
                    try {
                        if (!TARGET.equals(resources.getResourcePackageName(id))) return original;
                        entry = resources.getResourceEntryName(id);
                    } catch (Resources.NotFoundException ignored) { return original; }
                    group = dimensionGroup(entry);
                    dimensions.put(id, group);
                }
                // 只认媒体面板自己的角半径。media 组里还有 28dp 的小磁贴圆角，
                // 谁先被读到就用谁会让「跟随媒体」跟着一个不相干的资源走。
                if (stockMediaRadius <= 0 && original instanceof Number number
                    && "oplus_qs_media_panel_bg_corner_radius".equals(entry)) {
                    stockMediaRadius = number.floatValue();
                    info("stock media radius captured " + entry + " px=" + stockMediaRadius);
                }
                if (group.isEmpty() || !enabled()) return original;
                float value = radius(group, resources.getDisplayMetrics().density);
                once("res-" + id, "apply dimension=" + resources.getResourceEntryName(id) + " px=" + value);
                if (name.equals("getDimension")) return value;
                return Math.round(value);
            });
            info("hooked Resources." + name);
        }
    }
    private String dimensionGroup(String name) {
        return switch (name) {
            case "qs_hl_tile_corner_radius_circle", "qs_hl_tile_corner_radius_circle_oneplus",
                 "qs_hl_tile_corner_radius_round_rect", "qs_hl_tile_corner_radius_semicircle",
                 "qs_hl_tile_corner_radius_square", "qs_tile_corner_radius_default", "qs_quick_cornerradius",
                 "separate_card_corner_radius_circle", "separate_card_corner_radius_round_rect",
                 "separate_card_corner_radius_semicircle", "separate_card_corner_radius_square",
                 "oos_separate_card_corner_radius_circle", "oos_separate_card_corner_radius_round_rect",
                 "oos_separate_card_corner_radius_semicircle", "oos_separate_card_corner_radius_square" -> "tile";
            case "qs_detail_bg_corner_radius" -> "detail";
            case "oplus_media_output_radius" -> "media_output";
            case "media_panel_container_photo_radius", "oplus_media_panel_container_photo_radius",
                 "oplus_qs_media_panel_bg_corner_radius", "qs_hl_media_tile_corner_radius_circle" -> "media";
            default -> "";
        };
    }
    private void installSlider(ClassLoader loader) throws Throwable {
        Class<?> slider = loader.loadClass("com.oplus.systemui.qs.base.seek.OplusQsVerticalSeekBar");
        Class<?> parent = slider.getSuperclass();
        Field currentProgress = field(parent, "mCurProgressRadius");
        Field currentBackground = field(parent, "mCurBackgroundRadius");
        Field progressWeight = field(parent, "mProgressRoundCornerWeight");
        Field backgroundWeight = field(parent, "mBackgroundRoundCornerWeight");
        Field smoothSupport = field(parent, "mIsSupportSmoothRoundCorner");
        Field mixColor = field(slider, "isDrawingWithMixColor");
        Field smoothStyle = field(parent, "mSmoothStyleType");
        Method onDraw = slider.getDeclaredMethod("onDraw", Canvas.class);
        hook(onDraw).setId("qs-slider-draw").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if (!enabled()) return chain.proceed();
            View view = (View) chain.getThisObject();
            float progress = currentProgress.getFloat(view), background = currentBackground.getFloat(view);
            float stockProgressWeight = progressWeight.getFloat(view), stockBackgroundWeight = backgroundWeight.getFloat(view);
            String category = ViewCategory.of(view);
            float value = radiusFor(category == null ? "slider" : category, view);
            // The slider draws its own corner with this weight; 0 means plain arcs while cards use G2.
            float curveWeight = CurvePolicy.sliderWeight(preferences().getInt("curve", 0));
            // Modify only rendering; original radii also determine track geometry in parent.draw().
            currentProgress.setFloat(view, value); currentBackground.setFloat(view, value);
            progressWeight.setFloat(view, curveWeight); backgroundWeight.setFloat(view, curveWeight);
            once("slider", "apply QS slider px=" + value + " weight=" + curveWeight
                + " stockWeights=" + stockProgressWeight + "/" + stockBackgroundWeight + " smoothSupport=" + smoothSupport.getBoolean(view)
                + " mixColor=" + mixColor.getBoolean(view) + " smoothStyleType=" + smoothStyle.getInt(view));
            try { return chain.proceed(); }
            finally {
                currentProgress.setFloat(view, progress); currentBackground.setFloat(view, background);
                progressWeight.setFloat(view, stockProgressWeight); backgroundWeight.setFloat(view, stockBackgroundWeight);
            }
        });
        info("hooked QS vertical slider onDraw");
    }
    private void installSliderBlur(ClassLoader loader) throws Throwable {
        Class<?> manager = loader.loadClass("com.oplus.systemui.qs.base.util.QsSeekBarBlurManager");
        Class<?> blurConfig = loader.loadClass("com.oplusos.systemui.common.blurability.BlurConfig");
        Method configPath = blurConfig.getMethod("setPathProvider",
            loader.loadClass("com.oplus.posteffect.path.BlurDrawablePathProvider"));
        Method getProxy = loader.loadClass("com.oplusos.systemui.common.blurability.drawable.AutoBlurDrawable")
            .getMethod("getViewBlurProxy");
        Method proxyConfig = loader.loadClass("com.oplusos.systemui.common.blurability.ViewBlurProxy")
            .getMethod("getBlurConfig");
        Method proxyApply = loader.loadClass("com.oplusos.systemui.common.blurability.ViewBlurProxy")
            .getMethod("applyBlurConfig");
        for (Method method : manager.getDeclaredMethods()) {
            String name = method.getName();
            int radiusIndex;
            if (name.equals("applyBlurConfig")) radiusIndex = 1;
            else if (name.equals("createSeekBarBlurDrawable")) radiusIndex = 2;
            else continue;
            final int index = radiusIndex;
            hook(method).setId("slider-blur-" + name).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if (!enabled()) return chain.proceed();
                Object[] args = chain.getArgs().toArray();
                View owner;
                if (name.equals("createSeekBarBlurDrawable")) owner = (View) args[0];
                else {
                    Object autoBlur = args[3];
                    Object proxy = autoBlur.getClass().getMethod("getViewBlurProxy").invoke(autoBlur);
                    owner = (View) proxy.getClass().getMethod("getView").invoke(proxy);
                }
                String category = ViewCategory.of(owner);
                String group = category == null ? "slider" : category;
                int curve = preferences().getInt("curve", 0);
                args[index] = radiusFor(group, owner);
                // Radius weight 0 makes the blur drawable fall back to plain arcs; smooth mode needs G2.
                args[index + 1] = CurvePolicy.sliderWeight(curve);
                once("slider-owner-" + name + "-" + owner.getClass().getName(),
                    "slider " + name + " owner=" + owner.getClass().getName() + " id=" + ViewCategory.id(owner)
                        + " category=" + category + " px=" + args[index] + " weight=" + args[index + 1]);
                Object result = chain.proceed(args);
                // Give the slider fill the same path as cards, so fill and contour share one shape.
                if (name.equals("createSeekBarBlurDrawable") && result != null) {
                    Object proxy = getProxy.invoke(result);
                    Object config = proxyConfig.invoke(proxy);
                    configPath.invoke(config, outline(group));
                    proxyApply.invoke(proxy);
                }
                return result;
            });
            info("hooked slider blur " + name);
        }
    }
    private void installQuickEntrance(ClassLoader loader) throws Throwable {
        Class<?> proxy = loader.loadClass("com.oplus.systemui.plugins.qs.quickentrance.QuickEntranceItemViewBackgroundProxy");
        Method refresh = proxy.getDeclaredMethod("refreshViewBackground");
        Method getOutline = proxy.getMethod("getOutlineProvider");
        Method getDrawable = proxy.getMethod("getBgDrawable");
        Method update = outlineConstructor.getDeclaringClass().getMethod("update", float.class, Float.class);
        hook(refresh).setId("quick-entrance").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            if (enabled()) {
                Object owner = chain.getThisObject();
                Object bg = getDrawable.invoke(owner);
                String category = ViewCategory.of(drawableOwner(bg));
                if (category == null) category = "edit";
                View ownerView = drawableOwner(bg);
                if (isIconGroup(category)) {
                    // Stock quick-entrance glow is already circular; leave it untouched.
                    return result;
                }
                // Round icon buttons clamp the path to half their short edge; force the same value here.
                float entryRadius = ownerView == null ? radiusFor(category, null)
                    : Math.min(radiusFor(category, ownerView), Math.min(ownerView.getWidth(), ownerView.getHeight()) / 2.0f);
                update.invoke(getOutline.invoke(owner), entryRadius, weight());
                Object drawable = bg;
                drawable.getClass().getMethod("invalidatePath").invoke(drawable);
                once("quick-entrance-" + (ownerView == null ? "?" : ownerView.getClass().getSimpleName()),
                    "quick entrance owner=" + (ownerView == null ? "?" : ownerView.getClass().getName())
                        + " id=" + (ownerView == null ? "?" : ViewCategory.id(ownerView))
                        + " category=" + category + " radius=" + entryRadius + " weight=" + weight()
                        + " drawable=" + drawable.getClass().getName());
            }
            return result;
        });
        info("hooked quick entrance background");
    }
    private void installDeviceCards(ClassLoader loader) throws Throwable {
        Class<?> drawable = loader.loadClass("com.oplus.systemui.plugins.drawable.PluginDrawable");
        Method setRadius = drawable.getMethod("setCornerRadius", float.class, Float.class);
        for (String simple : new String[]{"SquareDeviceCardView", "SquareEntranceCardView"}) {
            Class<?> card = loader.loadClass("com.oplus.deviceplugin.sdk.ui.view.separatecardview." + simple);
            Method refresh = card.getDeclaredMethod("g");
            String category = simple.equals("SquareDeviceCardView") ? "device" : "device_space";
            Method getBlur = card.getMethod("getBlurDrawable");
            hook(refresh).setId("device-" + simple).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                if (!enabled()) return result;
                Object owner = chain.getThisObject();
                Object blur = getBlur.invoke(owner);
                View view = (View) owner;
                if (blur != null) setRadius.invoke(blur, radiusFor(category, view), weight());
                for (String idName : new String[]{"square_device_constraintlayout", "square_entrance_constraintLayout"}) {
                    int id = view.getResources().getIdentifier(idName, "id", TARGET);
                    View child = id == 0 ? null : view.findViewById(id);
                    if (child == null) continue;
                    if (drawable.isInstance(child.getBackground())) setRadius.invoke(child.getBackground(), radiusFor(category, child), weight());
                    child.setOutlineProvider((android.view.ViewOutlineProvider) outline(category));
                    child.setClipToOutline(true);
                    child.invalidateOutline();
                }
                view.setOutlineProvider((android.view.ViewOutlineProvider) outline(category));
                view.setClipToOutline(true);
                view.invalidateOutline();
                once(simple, "apply device card=" + simple + " radius=" + radius(category, density()));
                return result;
            });
            info("hooked device card " + simple);
        }
    }
    private View drawableOwner(Object drawable) {
        java.lang.ref.WeakReference<View> reference = drawableOwners.get(drawable);
        View view = reference == null ? null : reference.get();
        return view != null ? view : ViewCategory.owner(drawable);
    }
    private void installOwnedGeometry(ClassLoader loader) throws Throwable {
        Class<?> delegate = loader.loadClass(BASE + "model.TileDrawableDelegate");
        Field ownerField = field(delegate, "drawable");
        Method getProvider = delegate.getDeclaredMethod("getPathProvider");
        hook(getProvider).setId("owned-provider").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object original = chain.proceed();
            if (!enabled()) return original;
            Object drawable = ownerField.get(chain.getThisObject());
            View view = drawableOwner(drawable);
            String category = ViewCategory.of(view);
            if (category == null) return original;
            return outlineAt(effectiveRadius(category, view), weight());
        });
        Class<?> mixed = loader.loadClass(BASE + "drawable.MixColorTileDrawable");
        Class<?> builder = loader.loadClass(BASE + "drawable.MixColorTileDrawable$Builder");
        for (Method method : builder.getDeclaredMethods()) {
            if (!method.getName().equals("build") || method.isBridge()) continue;
            hook(method).setId("owned-builder").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                if (result != null) drawableOwners.put(result, new java.lang.ref.WeakReference<>((View) chain.getArg(0)));
                return result;
            });
        }
        Method invalidate = mixed.getDeclaredMethod("invalidatePath");
        Method draw = mixed.getDeclaredMethod("draw", Canvas.class);
        hook(draw).setId("owned-draw").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object drawable = chain.getThisObject();
            if (enabled()) {
                View view = drawableOwner(drawable);
                String category = ViewCategory.of(view);
                if (category != null) {
                    Object target = outlineAt(effectiveRadius(category, view), weight());
                    if (lastDrawOutline.put(drawable, target) != target) {
                        invalidate.invoke(drawable);
                        once("owner-" + category, "owner geometry=" + category + " radius=" + effectiveRadius(category, view) + " view=" + ViewCategory.id(view));
                    }
                }
            }
            return chain.proceed();
        });
        // Touch-light clipping must use the same shape as the drawable, not an old pool singleton.
        Class<?> spot = loader.loadClass("com.oplus.systemui.qs.base.spotlight.SharedSpotLightEffect");
        Method touch = spot.getDeclaredMethod("onTouchEvent", View.class, android.view.MotionEvent.class);
        hook(touch).setId("owned-spot-context").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            View view = (View) chain.getArg(0);
            String category = ViewCategory.of(view);
            if (enabled() && category != null) {
                for (Class<?> type=view.getClass(); type!=null && type!=View.class; type=type.getSuperclass()) {
                    try {
                        Method update = type.getDeclaredMethod("updateSpotLightPath", android.graphics.Path.class, Object.class);
                        String id = "spot-path-" + type.getName();
                        if (logged.add(id)) {
                            hook(update).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(pathChain -> {
                                View host = (View) pathChain.getThisObject();
                                String group = ViewCategory.of(host);
                                if (!enabled() || group == null) return pathChain.proceed();
                                android.graphics.Path path = (android.graphics.Path) pathChain.getArg(0);
                                android.graphics.drawable.GradientDrawable bounds = new android.graphics.drawable.GradientDrawable();
                                bounds.setBounds(0, 0, host.getWidth(), host.getHeight());
                                Object shape = outline(group);
                                Method pathMethod = shape.getClass().getMethod("updatePath", android.graphics.drawable.Drawable.class,
                                    android.graphics.Path.class, loader.loadClass("com.oplus.graphics.OplusPath"), Object.class);
                                pathMethod.invoke(shape, bounds, path, null, pathChain.getArg(1));
                                return null;
                            });
                        }
                        break;
                    } catch (NoSuchMethodException ignored) {}
                }
            }
            return chain.proceed();
        });
        info("hooked owner-aware QS drawables and touch paths");
    }
    private void installStrokeGeometry(ClassLoader loader) throws Throwable {
        Class<?> proxy = loader.loadClass("com.oplusos.systemui.common.blurability.ViewBlurProxy");
        Method getView = proxy.getMethod("getView");
        Method getConfig = proxy.getMethod("getBlurConfig");
        Class<?> config = loader.loadClass("com.oplusos.systemui.common.blurability.BlurConfig");
        Method getCorner = config.getMethod("getGradientStrokeCornerParam");
        Method setPath = config.getMethod("setPathProvider", loader.loadClass("com.oplus.posteffect.path.BlurDrawablePathProvider"));
        Method setConfigRadius = config.getMethod("setCornerRadius", float.class);
        Method setConfigWeight = config.getMethod("setRadiusWeight", Float.class);
        Class<?> corners = loader.loadClass("com.oplus.posteffect.params.CornerParams");
        Class<?> types = loader.loadClass("com.oplus.posteffect.params.CornerType");
        Method setType = corners.getMethod("setType", types);
        Method setRadius = corners.getMethod("setRadius", float.class);
        Method setWeight = corners.getMethod("setWeight", float.class);
        Object full = types.getField("FULL").get(null), smooth = types.getField("G2").get(null);
        Method apply = proxy.getMethod("applyBlurConfig");
        hook(apply).setId("owned-material-corner").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if (enabled()) {
                View view = (View) getView.invoke(chain.getThisObject());
                String category = ViewCategory.of(view);
                // Sliders use this same pipeline; skipping them left their fill on blur-drawable arcs.
                // Icon buttons keep their stock circular glow; overriding it made the ring squarer than the fill.
                // Icon buttons keep their stock circular glow; the fill is already clamped to a circle there.
                if (category != null && !isIconGroup(category)) {
                    Object cfg = getConfig.invoke(chain.getThisObject());
                    Object corner = getCorner.invoke(cfg);
                    Float w = weight();
                    float shared = effectiveRadius(category, view);
                    setPath.invoke(cfg, outlineAt(shared, w));
                    setConfigRadius.invoke(cfg, shared);
                    setConfigWeight.invoke(cfg, w);
                    setType.invoke(corner, w == null ? full : smooth);
                    setRadius.invoke(corner, shared);
                    setWeight.invoke(corner, w == null ? 1.0f : w);
                    once("material-" + category, "material geometry=" + category + " type=" + (w == null ? "FULL" : "G2")
                        + " radius=" + shared + " wanted=" + radius(category, density())
                        + " size=" + view.getWidth() + "x" + view.getHeight());
                }
            }
            return chain.proceed();
        });
        info("hooked material contour owner geometry");
    }
    private void installStrokeClamp(ClassLoader loader) throws Throwable {
        // Round symbols (edit / settings) get their radius clamped by the path but not by the stroke,
        // so the glow outline stays square-cornered. Clamp every provider-driven stroke the same way.
        Class<?> provider = loader.loadClass("com.oplusos.systemui.common.outline.CornerOutlineProvider");
        Class<?> autoBlur = loader.loadClass("com.oplusos.systemui.common.blurability.drawable.AutoBlurDrawable");
        Class<?> template = loader.loadClass("com.oplusos.systemui.common.util.GradientStrokeLineAdapter$StrokeParamsTemplate");
        Method updateStroke = provider.getMethod("updateStrokeParams", autoBlur, template);
        Class<?> config = loader.loadClass("com.oplusos.systemui.common.blurability.BlurConfig");
        Method getConfig = loader.loadClass("com.oplusos.systemui.common.blurability.ViewBlurProxy").getMethod("getBlurConfig");
        Method getProxy = autoBlur.getMethod("getViewBlurProxy");
        Method getCorner = config.getMethod("getGradientStrokeCornerParam");
        Class<?> corners = loader.loadClass("com.oplus.posteffect.params.CornerParams");
        Method getRadius = corners.getMethod("getRadius");
        Method setRadius = corners.getMethod("setRadius", float.class);
        hook(updateStroke).setId("stroke-clamp").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            if (!enabled()) return result;
            android.graphics.drawable.Drawable drawable = (android.graphics.drawable.Drawable) chain.getArg(0);
            android.graphics.Rect bounds = drawable.getBounds();
            if (bounds.width() <= 0 || bounds.height() <= 0) return result;
            android.graphics.drawable.Drawable.Callback callback = drawable.getCallback();
            View host = callback instanceof View candidate ? candidate : null;
            float limit;
            String category = ViewCategory.of(host);
            // Icon buttons keep the stock circular glow; clamping only their stroke would break the pair.
            if (isIconGroup(category)) return result;
            if (host != null && host.getWidth() > 0 && host.getHeight() > 0) {
                limit = Math.min(host.getWidth(), host.getHeight()) / 2.0f;
            } else {
                limit = Math.min(bounds.width(), bounds.height()) / 2.0f;
            }
            Object proxy = getProxy.invoke(drawable);
            Object corner = getCorner.invoke(getConfig.invoke(proxy));
            float current = (Float) getRadius.invoke(corner);
            once("stroke-probe-" + category, "stroke probe current=" + current
                + " limit=" + limit + " category=" + category + " bounds=" + bounds.width() + "x" + bounds.height()
                + " host=" + (host == null ? "null" : host.getWidth() + "x" + host.getHeight()));
            if (current > limit) {
                setRadius.invoke(corner, limit);
            }
            return result;
        });
        info("hooked stroke radius clamp");
    }
    private void installMediaLightGeometry(ClassLoader loader) throws Throwable {
        String prefix = "com.oplus.systemui.qs.media.multilight.";
        Class<?> background = loader.loadClass(prefix + "OplusQsMediaBackgroundDrawable");
        Class<?> lights = loader.loadClass(prefix + "MultiLightDrawable");
        Method set = lights.getMethod("setCornerParams", Integer.class, Float.class, Float.class);
        Field ownedLight = field(background, "mediaLightDrawable");
        Method draw = background.getDeclaredMethod("draw", Canvas.class);
        Map<Object, String> applied = Collections.synchronizedMap(new WeakHashMap<>());
        Method stockUpdate = background.getDeclaredMethod("setCornerParams", float.class, Float.class);
        hook(stockUpdate).setId("media-light-stock-update").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            Object light = ownedLight.get(chain.getThisObject());
            if (light != null) applied.remove(light);
            return result;
        });
        // Reconcile only when changed: the OEM setter invalidates its callback.
        hook(draw).setId("media-light-geometry").setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if (enabled()) {
                Object light = ownedLight.get(chain.getThisObject());
                if (light != null) {
                    int curve = preferences().getInt("curve", 0);
                    View mediaView = ViewCategory.owner(chain.getThisObject());
                    float r = radiusFor("media", mediaView);
                    String key = curve + ":" + r;
                    if (!key.equals(applied.get(light))) {
                        set.invoke(light, CurvePolicy.mediaCornerType(curve), r, CurvePolicy.shaderWeight(curve));
                        applied.put(light, key);
                        once("media-light", "media light geometry type=" + CurvePolicy.mediaCornerType(curve) + " radius=" + r);
                    }
                }
            }
            return chain.proceed();
        });
        info("hooked media multilight corner geometry");
    }
    private Field field(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> cursor = type; cursor != null; cursor = cursor.getSuperclass()) {
            try { Field f = cursor.getDeclaredField(name); f.setAccessible(true); return f; }
            catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }
    private void info(String message) { log(Log.INFO, TAG, message); }
    private void once(String key, String message) { if (logged.add(key)) info(message); }
}
