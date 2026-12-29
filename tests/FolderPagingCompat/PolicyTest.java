package dev.local.folderpaging;
public final class PolicyTest {
    static final String ICON = "com.android.launcher3.folder.FlexibleFolderIcon";
    static final String TOUCH = "com.android.launcher3.folder.big.BigFolderTouchController";
    static StackTraceElement frame(String c,String m) { return new StackTraceElement(c,m,"Test",1); }
    static boolean page(int x,int y,int pages,String c,String method) {
        return pages > 1 && Paging.accept(x==2 && y==2,x,y,new StackTraceElement[]{frame(c,method)});
    }
    public static void main(String[] args) {
        assert page(2,2,2,TOUCH,"onTouchEvent");
        assert page(2,3,2,TOUCH,"onTouchEvent") : "2x3: multiple pages blocked";
        for (int x=1;x<=6;x++) for (int y=1;y<=6;y++) {
            assert page(x,y,2,TOUCH,"onTouchEvent") == (x>=2 && y>=2);
            assert !page(x,y,1,TOUCH,"onTouchEvent");
        }
        for (String name:new String[]{"o","onScrollPageStart","updateIndicator","exposureForWorkspace","snapDesPageForDrag"})
            assert page(4,3,2,ICON,name);
        assert page(3,2,2,"com.android.launcher.Launcher","getFirstMatchForAppClose");
        assert !page(3,3,2,ICON,"onMeasure");
        assert !page(3,3,2,"com.android.launcher3.folder.big.FolderManager","convertFolder");
        assert !Paging.accept(false,2,3,new StackTraceElement[]{frame("com.android.launcher3.model.data.FolderInfo","isCurrentDisplayFourGrid"),frame(TOUCH,"onTouchEvent")});
        assert !Paging.accept(false,2,3,new StackTraceElement[0]);
        assert !Paging.accept(false,2,2,new StackTraceElement[]{frame(TOUCH,"onTouchEvent")});
        assert Paging.accept(false,2,3,new StackTraceElement[]{frame("com.android.launcher3.model.data.ItemInfo","hasGrid2x2"),frame(TOUCH,"onTouchEvent")});
        System.out.println("PASS: 36 shapes x multi/single, caller isolation, nested layout, stock result");
    }
}
