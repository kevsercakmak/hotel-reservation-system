package com.hotel.reservation.security;

public final class KisiselVeriMaskeleme {

    private KisiselVeriMaskeleme() {
    }

    /**
     * 11 haneli T.C. Kimlik Numarası biçim kontrolü (11 rakam).
     */
    public static boolean tcKimlikGecerliMi(String tc) {
        return tc != null && tc.matches("^\\d{11}$");
    }

    public static String maskTc(Object raw) {
        if (raw == null) return "-";
        String s = raw.toString().trim();
        if (s.length() < 6) return "*****";
        return s.substring(0, 3) + "******" + s.substring(s.length() - 2);
    }

    public static String maskTelefon(Object raw) {
        if (raw == null) return "-";
        String s = raw.toString().trim();
        if (s.length() < 7) return "***";
        return s.substring(0, 4) + "***" + s.substring(s.length() - 4);
    }

    public static String maskEposta(Object raw) {
        if (raw == null) return "-";
        String s = raw.toString().trim();
        int at = s.indexOf('@');
        if (at <= 0) return "***";
        if (at == 1) return "*" + s.substring(at);
        return s.charAt(0) + "***" + s.substring(at);
    }
}
