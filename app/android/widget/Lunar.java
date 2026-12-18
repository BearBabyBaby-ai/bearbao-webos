package com.bearbaby.webos;

/** 農曆換算（2019～2046 年，依天文曆法資料預先算好） */
final class Lunar {
    private static final int FIRST = 2019;
    /* 每年農曆正月初一距 1970/01/01 的天數 */
    private static final int[] NEW_YEAR = {17932, 18286, 18670, 19024, 19379, 19763, 20117, 20501, 20855, 21209, 21593, 21948, 22302, 22686, 23041, 23425, 23779, 24133, 24517, 24871, 25225, 25609, 25964, 26319, 26703, 27057, 27441, 27795};
    /* 每年各月：月份（L＝閏月）＋天數 */
    private static final String[] MONTHS = {
        "130 229 330 429 530 629 729 830 929 1029 1130 1230",
        "129 230 330 430 4L29 530 629 729 830 929 1030 1129 1230",
        "129 230 330 429 530 629 730 829 930 1029 1130 1229",
        "130 229 330 429 530 630 729 830 929 1030 1129 1230",
        "129 230 2L29 329 430 530 629 730 830 929 1030 1129 1230",
        "129 230 329 429 530 629 730 830 929 1030 1130 1229",
        "130 229 330 429 529 630 6L29 730 829 930 1030 1130 1229",
        "130 229 330 429 529 630 729 829 930 1030 1130 1229",
        "130 230 329 430 529 629 730 829 929 1030 1130 1229",
        "130 230 330 429 530 5L29 629 730 829 929 1030 1130 1229",
        "130 230 329 430 529 630 729 830 929 1029 1130 1230",
        "129 230 329 430 530 629 730 829 930 1029 1130 1229",
        "129 230 330 3L29 430 529 630 730 829 930 1029 1130 1229",
        "130 229 329 430 529 630 730 829 930 1030 1129 1230",
        "129 230 329 429 530 629 730 829 930 1030 1130 11L29 1230",
        "129 230 329 429 530 629 730 829 930 1030 1129 1230",
        "130 229 330 429 529 630 729 829 930 1030 1129 1230",
        "130 230 329 430 529 629 6L30 729 829 930 1029 1130 1230",
        "130 230 329 430 529 629 730 829 929 1030 1129 1230",
        "130 230 329 430 529 630 729 830 929 1029 1130 1229",
        "130 230 329 430 530 5L29 630 729 830 929 1030 1129 1229",
        "130 229 330 430 529 630 729 830 930 1029 1130 1229",
        "129 230 329 430 529 630 730 829 930 1030 1129 1230",
        "129 230 2L29 329 430 529 630 729 830 930 1029 1130 1230",
        "129 230 329 429 530 629 729 830 930 1029 1130 1230",
        "130 229 330 429 529 630 729 7L29 830 929 1030 1130 1230",
        "130 229 330 429 529 630 729 829 930 1029 1130 1230",
        "130 229 330 429 530 629 730 829 929 1030 1129 1230",
    };
    private static final String[] DAY = {"", "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十", "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十", "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"};
    private static final String[] MONTH = {"", "正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "臘月"};

    private Lunar() {}

    /** 傳入距 1970/01/01 的天數，回傳格子裡要顯示的農曆（初一顯示月份）；超出範圍回傳空字串 */
    static String label(long epochDay) {
        int i = -1;
        for (int k = 0; k < NEW_YEAR.length - 1; k++) if (epochDay >= NEW_YEAR[k] && epochDay < NEW_YEAR[k + 1]) { i = k; break; }
        if (i < 0) return "";
        long off = epochDay - NEW_YEAR[i];
        for (String tok : MONTHS[i].split(" ")) {
            boolean leap = tok.contains("L");
            int len = Integer.parseInt(tok.substring(tok.length() - 2));
            int m = Integer.parseInt(tok.substring(0, tok.length() - 2 - (leap ? 1 : 0)));
            if (off < len) {
                int day = (int) off + 1;
                return day == 1 ? (leap ? "閏" : "") + MONTH[m] : DAY[day];
            }
            off -= len;
        }
        return "";
    }

    /** 農曆月／日（閏月回傳負月），超出範圍回傳 null */
    static int[] monthDay(long epochDay) {
        int i = -1;
        for (int k = 0; k < NEW_YEAR.length - 1; k++) if (epochDay >= NEW_YEAR[k] && epochDay < NEW_YEAR[k + 1]) { i = k; break; }
        if (i < 0) return null;
        long off = epochDay - NEW_YEAR[i];
        for (String tok : MONTHS[i].split(" ")) {
            boolean leap = tok.contains("L");
            int len = Integer.parseInt(tok.substring(tok.length() - 2));
            int m = Integer.parseInt(tok.substring(0, tok.length() - 2 - (leap ? 1 : 0)));
            if (off < len) return new int[]{leap ? -m : m, (int) off + 1};
            off -= len;
        }
        return null;
    }

    /** 完整農曆小字：初一顯示月份加初一，十五顯示十五 */
    static String labelFull(long epochDay) {
        int[] md = monthDay(epochDay);
        if (md == null) return "";
        if (md[1] == 1) return (md[0] < 0 ? "閏" : "") + MONTH[Math.abs(md[0])] + "初一";
        return DAY[md[1]];
    }

    /** 農曆節慶 */
    static String festival(long epochDay) {
        int[] md = monthDay(epochDay);
        if (md == null || md[0] < 0) return "";
        if (md[0] == 1 && md[1] == 1) return "春節";
        if (md[0] == 1 && md[1] == 15) return "元宵節";
        if (md[0] == 5 && md[1] == 5) return "端午節";
        if (md[0] == 7 && md[1] == 7) return "七夕";
        if (md[0] == 7 && md[1] == 15) return "中元節";
        if (md[0] == 8 && md[1] == 15) return "中秋節";
        if (md[0] == 9 && md[1] == 9) return "重陽節";
        int[] nx = monthDay(epochDay + 1);
        if (md[0] == 12 && nx != null && nx[0] == 1 && nx[1] == 1) return "除夕";
        return "";
    }

    /* 24節氣：壽星公式（21世紀），雨水2026例外前一天 */
    private static final Object[][] TERM24 = {
        {1, "小寒", 5.4055}, {1, "大寒", 20.12}, {2, "立春", 3.87}, {2, "雨水", 18.73},
        {3, "驚蟄", 5.63}, {3, "春分", 20.646}, {4, "清明", 4.81}, {4, "穀雨", 20.1},
        {5, "立夏", 5.52}, {5, "小滿", 21.04}, {6, "芒種", 5.678}, {6, "夏至", 21.37},
        {7, "小暑", 7.108}, {7, "大暑", 22.83}, {8, "立秋", 7.5}, {8, "處暑", 23.13},
        {9, "白露", 7.646}, {9, "秋分", 23.042}, {10, "寒露", 8.318}, {10, "霜降", 23.438},
        {11, "立冬", 7.438}, {11, "小雪", 22.36}, {12, "大雪", 7.18}, {12, "冬至", 21.94}
    };

    static String term(long epochDay) {
        java.util.GregorianCalendar g = new java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC"));
        g.setTimeInMillis(epochDay * 86400000L);
        int y = g.get(java.util.Calendar.YEAR), m = g.get(java.util.Calendar.MONTH) + 1, d = g.get(java.util.Calendar.DAY_OF_MONTH);
        int Y = y % 100;
        for (Object[] t : TERM24) {
            if ((Integer) t[0] != m) continue;
            int dd = (int) Math.floor(Y * 0.2422 + (Double) t[2]) - Y / 4;
            if (y == 2026 && "雨水".equals(t[1])) dd--;
            if (dd == d) return (String) t[1];
        }
        return "";
    }
}
