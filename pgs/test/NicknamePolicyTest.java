package dev.pgs;

public final class NicknamePolicyTest {
    private static void equal(String expected, String actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + " but got " + actual);
    }
    public static void main(String[] args) {
        equal("Pika 98", NicknamePolicy.render("{name} {iv}", "Pika", "15/14/15", "", ""));
        equal("15/0/15", NicknamePolicy.render("{a}/{d}/{s}", "", "15/0/15", "", ""));
        equal("L50.5 R1", NicknamePolicy.render("L{lvl} R{rank}", "", "", "50,5", "1"));
        equal("0", NicknamePolicy.render("{iv}", "", "0/0/0", "", ""));
        equal("100", NicknamePolicy.render("{iv}", "", "15/15/15", "", ""));
        equal("Água", NicknamePolicy.render("{name}", "Água", "", "", ""));
        equal(null, NicknamePolicy.render("{iv}", "", "15/16/15", "", ""));
        equal(null, NicknamePolicy.render("{iv}", "", "15/15/", "", ""));
        equal(null, NicknamePolicy.render("{lvl}", "", "", "50.1", ""));
        equal(null, NicknamePolicy.render("{lvl}", "", "", "52", ""));
        equal(null, NicknamePolicy.render("{rank}", "", "", "", "4097"));
        equal(null, NicknamePolicy.render("{unknown}", "", "", "", ""));
        equal(null, NicknamePolicy.render("{name", "", "", "", ""));
        equal(null, NicknamePolicy.render("x}", "", "", "", ""));
        equal(null, NicknamePolicy.render("{name}", "1234567890123", "", "", ""));
        equal(null, NicknamePolicy.render("{name}", "name\n", "", "", ""));
        equal("123456789012", NicknamePolicy.render("{name}", "123456789012", "", "", ""));
        equal("é", NicknamePolicy.render("{name}", "é", "", "", ""));
        equal(null, NicknamePolicy.render("{name}", "", "", "", ""));
    }
}
