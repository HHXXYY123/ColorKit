package dev.local.folderpaging;
public class MotionTest {
    public static void main(String[] args) {
        for (int w=2; w<=6; w++) {
            assert Motion.applies(w,1) : w + "x1: preview correction skipped";
            for (int h=2; h<=6; h++) assert Motion.applies(w,h) : "lost multi-row correction";
            assert !Motion.applies(w,0) && !Motion.applies(w,-1);
        }
        for (int h=1; h<=6; h++) {
            assert !Motion.applies(1,h) && !Motion.applies(0,h) && !Motion.applies(-1,h);
        }
        // 实机对照：返回时动画图标位于展开目标上方，不能沿用收起预览的负号。
        assert Motion.returnOffset(false, true, 122f, 2597, 695, 695) == 122f : "return missed header shift";
        for(float dy : new float[]{122,-42,0,48.5f}) {
            assert Motion.returnOffset(false,true,dy,2597,695,695)==dy;
            assert Motion.returnOffset(false,true,dy,2597,695,695+dy)==0;
            assert Motion.returnOffset(true,true,dy,2597,695,695)==0;
            assert Motion.returnOffset(false,false,dy,2597,695,695)==0;
            assert Motion.returnOffset(false,true,dy,2597,695,711)==0;
            assert Motion.returnOffset(false,true,Float.NaN,2597,695,695)==0;
            assert Motion.returnOffset(false,true,1800,2597,695,695)==0;
            assert Math.abs(dy+Motion.offset(dy,true,0))<0.01 : "opening preview has drift: "+dy;
            assert Motion.offset(dy,true,1)==0;
            assert Motion.offset(dy,false,0)==0;
            assert Math.abs(dy+Motion.offset(dy,false,1))<0.01;
            assert Motion.offset(dy,false,2)==-dy;
            for(int i=0;i<=100;i++) {
                float p=i/100f;
                assert Math.abs(Motion.offset(dy,true,p))<=Math.abs(dy);
                assert Math.abs(Motion.offset(dy,false,p))<=Math.abs(dy);
            }
        }
        System.out.println("PASS: return target, 2x1..6x1, multi-row, excluded small/invalid spans, animation endpoints, signed shifts, zero, clamping");
    }
}
