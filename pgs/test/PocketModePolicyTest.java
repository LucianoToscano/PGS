package dev.pgs;

public final class PocketModePolicyTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        PocketModePolicy p = new PocketModePolicy();
        check(!p.shouldDim(0));
        p.sample(0f, 5f, 100);
        check(!p.shouldDim(599));
        check(p.shouldDim(600));
        p.dismiss();
        p.sample(0f, 5f, 1000);
        check(!p.shouldDim(5000));
        p.sample(5f, 5f, 5001);
        p.sample(0f, 5f, 5100);
        check(!p.shouldDim(5599));
        check(p.shouldDim(5600));
        p.sample(Float.NaN, 5f, 5601);
        check(!p.shouldDim(9999));
        p.sample(-1f, 5f, 10000);
        check(!p.shouldDim(11000));
        p.sample(0f, 0f, 12000);
        check(!p.shouldDim(13000));
        p.sample(0f, 5f, 14000);
        p.sample(0f, 5f, 13000);
        check(!p.shouldDim(13499));
        check(p.shouldDim(13500));
        p.reset();
        check(!p.shouldDim(15000));
        // An explicit tap keeps the display available until a real uncover or a session reset.
        p.sample(0f, 5f, 20000);
        check(p.shouldDim(20500));
        p.dismiss();
        p.sample(1f, 5f, 21000);
        check(!p.shouldDim(30000));
        p.reset();
        check(!p.shouldDim(40000));
        p.sample(0f, 5f, 40000);
        check(!p.shouldDim(40499) && p.shouldDim(40500));
        System.out.println("PocketModePolicyTest: PASS");
    }
}
