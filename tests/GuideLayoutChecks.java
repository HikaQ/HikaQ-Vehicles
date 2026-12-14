import com.example.j35a.visual.GuideLayout;

public final class GuideLayoutChecks {
    private static int checks;
    static void run() {
        check(GuideLayout.ground(false,0), "stationary on runway");
        check(GuideLayout.ground(true,-1), "contact before height update");
        check(!GuideLayout.ground(false,-1), "missing terrain");
        check(!GuideLayout.ground(false,0.19f), "liftoff");
        check(!GuideLayout.ground(false,100), "airborne hold");
        for (int width : new int[]{320,356,427,534,640,800,960,1280,1920}) {
            for (int height : new int[]{240,270,300,360,450,540,720,1080}) {
                for (int rows : new int[]{11,12,13,14,15}) {
                    for (int content : new int[]{92,116,155,181}) {
                        var box=GuideLayout.fit(width,height,rows,content);
                        float bottom=box.y()+box.scale()*GuideLayout.height(rows);
                        check(box.scale()>0 && box.scale()<=1,"scale");
                        check(box.y()>=44 && bottom<=height-44,"status and hotbar");
                        check(Math.abs((box.y()+bottom)-height)<=1.01,"center");
                        check(box.x()>=0 && box.x()+box.scale()*content<=width*.22+.01,"cockpit");
                        float status=GuideLayout.statusScale(width,height,content);
                        check(status>0 && status<=1 && status*content<=width*.30+.01,"speed strip");
                    }
                }
            }
        }
        System.out.println("Control guide: "+checks+" checks passed");
    }

    private static void check(boolean ok, String label) {
        checks++;
        if(!ok) throw new AssertionError(label);
    }
}
