package dev.pgs;

public final class ScannerAlertPolicyTest {
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void main(String[] args) {
        check(ScannerAlertPolicy.classify(false, 150, 15, 15, 15) == null);
        check(ScannerAlertPolicy.classify(true, 0, 15, 15, 15) == null);
        check(ScannerAlertPolicy.classify(true, 25, 15, 15, 15) == ScannerAlertPolicy.Kind.SHUNDO);
        check(ScannerAlertPolicy.classify(true, 150, 15, 15, 15) == ScannerAlertPolicy.Kind.SHUNDO);
        check(ScannerAlertPolicy.classify(true, 150, -1, -1, -1) == ScannerAlertPolicy.Kind.LEGENDARY);
        check(ScannerAlertPolicy.classify(true, 25, 15, 15, -1) == ScannerAlertPolicy.Kind.SHINY);
        check(ScannerAlertPolicy.classify(true, 25, 15, 15, 16) == ScannerAlertPolicy.Kind.SHINY);
        ScannerAlertPolicy.Receipts ids = new ScannerAlertPolicy.Receipts();
        check(!ids.accept(null) && !ids.accept("") && !ids.accept("0") && !ids.accept("bad"));
        check(ids.accept("18446744073709551615") && !ids.accept("18446744073709551615"));
        ids.clear(); check(ids.accept("1") && !ids.accept("1"));
        for (int i = 2; i <= 257; ++i) check(ids.accept(String.valueOf(i)));
        check(ids.accept("1"));
    }
}
