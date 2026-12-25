package com.geosearch.search.model;

import com.geosearch.common.util.TextNormalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What people type before the name of a business: "nhà thuốc Greenmed". Many lists of shops leave it out or have
 * another word for it, "siêu thị ZenMart" is "Cửa hàng ZenMart". Kinds that start other names too are not here:
 * without accents, "quán ăn" is also the start of "Quán An Bình", and "chợ" that of "Cho thuê xe".
 */
public enum BusinessKind {
    /** These can sell anything, so a "cửa hàng" is only a "siêu thị" when it has the typed name. */
    SHOP("cua hang", "cua hang tien loi", "sieu thi", "sieu thi mini", "tap hoa", "tiem", "shop"),
    MALL("trung tam thuong mai"),
    PHARMACY("nha thuoc", "nha thuoc tay", "hieu thuoc", "quay thuoc", "tiem thuoc", "tiem thuoc tay"),
    HOSPITAL("benh vien", "benh vien da khoa"),
    CLINIC("phong kham", "phong kham da khoa"),
    DENTIST("nha khoa"),
    BANK("ngan hang"),
    HOTEL("khach san", "nha nghi"),
    RESTAURANT("nha hang"),
    CAFE("ca phe", "quan ca phe", "tiem ca phe"),
    TEA_SHOP("tra sua", "quan tra sua", "tiem tra sua"),
    BAKERY("tiem banh"),
    BOOKSHOP("nha sach", "hieu sach"),
    CINEMA("rap chieu phim", "rap phim"),
    GYM("phong gym", "phong tap", "phong tap gym"),
    LANGUAGE_CENTER("trung tam anh ngu", "trung tam ngoai ngu", "trung tam tieng anh"),
    BUILDING("toa nha", "chung cu", "can ho", "can ho chung cu"),
    PETROL_STATION("cay xang", "tram xang", "tram xang dau", "cua hang xang dau"),
    COMPANY("cong ty", "cong ty tnhh", "cong ty co phan");

    /** @param length how many words name the kind */
    record Start(BusinessKind kind, int length) {
    }

    private static final int MOST_WORDS = 4;
    private static final Map<List<String>, Start> STARTS = new HashMap<>();

    static {
        for (BusinessKind kind : values()) {
            for (String name : kind.names) {
                List<String> words = List.of(name.split(" "));
                STARTS.put(words, new Start(kind, words.size()));
            }
        }
    }

    private final String[] names;
    private final Set<String> initials;

    BusinessKind(String... names) {
        this.names = names;
        this.initials = Stream.of(names).filter(name -> name.contains(" "))
                .map(name -> Stream.of(name.split(" ")).map(word -> word.substring(0, 1)).collect(Collectors.joining()))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** "NT" can be a "nhà thuốc", but also something else. */
    boolean hasInitials(String word) {
        return initials.contains(word);
    }

    /** The words of all names of all kinds. */
    public static Set<List<String>> names() {
        return STARTS.keySet();
    }

    /** The longest one at the start of these words, null when there is none. */
    static Start startOf(List<String> words) {
        Start start = null;
        for (int length = Math.min(MOST_WORDS, words.size()); length > 0 && start == null; length--) {
            // "Nhà thuốc tây sơn" is a pharmacy in Tây Sơn, but "nhà thuốc tây sao mai" is Sao Mai.
            boolean startsAnArea = words.get(length - 1).equals("tay") && length + 1 == words.size()
                    && TextNormalizer.isSyllable(words.getLast());
            start = startsAnArea ? null : STARTS.get(words.subList(0, length));
        }
        return start;
    }
}
