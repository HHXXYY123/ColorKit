package dev.local.folderpaging;

final class Motion {
    static boolean applies(int spanX, int spanY) {
        // 单行宽文件夹也参与开合；分页条件更严格，不能复用 Paging.extended。
        return spanX >= 2 && spanY >= 1;
    }

    static float returnOffset(boolean launching, boolean open, float dy, int height,
                              float layoutTop, float targetTop) {
        // 应用退出只补被宿主忽略的父层平移。目标已变换、已回填或动画方向相反时不碰。
        if (launching || !open || height<=0 || !Float.isFinite(dy) || Math.abs(dy)>height/2f) return 0f;
        return Math.abs(targetTop-layoutTop)<0.01f ? dy : 0f;
    }

    // 预览端抵消父面板平移，展开端保留设置。用有界平滑曲线衔接，避免切换帧跳动。
    static float offset(float translation, boolean opening, float progress) {
        float t = Math.max(0f, Math.min(1f, progress));
        float fraction = t*t*(3f-2f*t);
        return -translation * (opening ? 1f-fraction : fraction);
    }
}
