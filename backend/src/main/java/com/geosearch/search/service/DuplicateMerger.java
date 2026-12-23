package com.geosearch.search.service;

import com.geosearch.common.util.TextNormalizer;
import com.geosearch.geography.service.AdminDirectory;
import com.geosearch.place.model.PlaceInfo;
import com.geosearch.search.model.SearchResult;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Recognises the same place returned twice. VietMap gives no coordinates, so two results are only the same place when
 * their names are equal and their distances from the focus do not differ, unless the addresses name other houses or
 * districts: branches of a chain can be equally far away in opposite directions. Without distances every part of the
 * dataset's address has to be in VietMap's, and between two VietMap results the addresses have to be equal. VietMap can
 * have the street in the name where the dataset has it in the address, so that is compared as well. What is not certain
 * stays in the list twice, because a wrong merge would hide a place.
 */
final class DuplicateMerger {

    private static final double SAME_DISTANCE_KM = 0.1;
    /** The kinds of district, which the addresses of one place cannot name differently. */
    private static final List<String> DISTRICTS = List.of("quan ", "huyen ");

    /** A result with the words that are compared, so that every text is split only once. */
    private record Entry(SearchResult.Ranked ranked, List<String> name, List<String> address, List<String> parts) {

        private static Entry of(SearchResult.Ranked ranked) {
            PlaceInfo info = ranked.result().info();
            return new Entry(ranked, TextNormalizer.searchWords(info.name()), TextNormalizer.searchWords(info.address()),
                    AdminDirectory.comparableParts(info.address()));
        }

        private PlaceInfo info() {
            return ranked.result().info();
        }

        private List<String> nameAndAddress() {
            List<String> words = new ArrayList<>(name);
            words.addAll(address);
            return words;
        }

        /** How far the distances from the focus are apart, null when one is unknown. */
        private Double gapTo(Entry other) {
            Double distance = info().distance();
            Double otherDistance = other.info().distance();
            return distance == null || otherDistance == null ? null : Math.abs(distance - otherDistance);
        }
    }

    /** A place of the dataset and a VietMap place that can be the same, by their positions. */
    private record Pair(int own, int vietmap, double gap) {
    }

    private DuplicateMerger() {
    }

    /**
     * The places of the dataset, followed by the VietMap places that are not among them. A place of the dataset takes
     * over what only its VietMap twin has. Each has at most one twin, the closest pairs first, so that a branch next
     * door is not lost.
     */
    static List<SearchResult.Ranked> merge(List<SearchResult.Ranked> dataset, List<SearchResult.Ranked> vietmap) {
        List<Entry> others = withoutRepeats(vietmap);
        List<Entry> own = others.isEmpty() ? List.of() : dataset.stream().map(Entry::of).toList();
        List<Pair> pairs = new ArrayList<>();
        for (int i = 0; i < own.size(); i++) {
            for (int j = 0; j < others.size(); j++) {
                if (isTwin(own.get(i), others.get(j))) {
                    Double gap = own.get(i).gapTo(others.get(j));
                    pairs.add(new Pair(i, j, gap == null ? 0 : gap));
                }
            }
        }
        pairs.sort(Comparator.comparingDouble(Pair::gap));

        List<SearchResult.Ranked> merged = new ArrayList<>(dataset);
        Set<Integer> usedOwn = new HashSet<>();
        Set<Integer> usedOthers = new HashSet<>();
        for (Pair pair : pairs) {
            if (!usedOwn.contains(pair.own) && !usedOthers.contains(pair.vietmap)) {
                usedOwn.add(pair.own);
                usedOthers.add(pair.vietmap);
                SearchResult.Ranked kept = dataset.get(pair.own);
                merged.set(pair.own, new SearchResult.Ranked(
                        kept.result().completedBy(others.get(pair.vietmap).ranked.result()), kept.score()));
            }
        }
        for (int j = 0; j < others.size(); j++) {
            if (!usedOthers.contains(j)) {
                merged.add(others.get(j).ranked);
            }
        }
        return merged;
    }

    private static List<Entry> withoutRepeats(List<SearchResult.Ranked> vietmap) {
        List<Entry> kept = new ArrayList<>();
        for (SearchResult.Ranked ranked : vietmap) {
            Entry entry = Entry.of(ranked);
            if (kept.stream().noneMatch(earlier -> isRepeat(earlier, entry))) {
                kept.add(entry);
            }
        }
        return kept;
    }

    private static boolean isRepeat(Entry earlier, Entry entry) {
        String refId = entry.info().refId();
        return refId != null && refId.equals(earlier.info().refId())
                || earlier.name.equals(entry.name) && !earlier.address.isEmpty()
                        && earlier.address.equals(entry.address) && !isApart(earlier.gapTo(entry));
    }

    private static boolean isTwin(Entry own, Entry other) {
        boolean sameName = own.name.equals(other.name);
        List<String> ownText = own.nameAndAddress();
        boolean sameText = ownText.equals(other.nameAndAddress());
        Double gap = own.gapTo(other);
        if (gap != null) {
            return (sameName || sameText || ownText.equals(other.name)) && !isApart(gap)
                    && !contradict(own.parts, other.parts);
        }
        // Without an address nothing says in which city the place is.
        return !own.address.isEmpty() && !other.address.isEmpty()
                && (sameText || sameName && other.parts.containsAll(own.parts));
    }

    /** Whether the addresses name other house numbers or districts. */
    private static boolean contradict(List<String> own, List<String> other) {
        String number = houseNumber(own);
        String otherNumber = houseNumber(other);
        if (!number.isEmpty() && !otherNumber.isEmpty() && !number.equals(otherNumber)) {
            return true;
        }
        return DISTRICTS.stream().anyMatch(kind -> {
            List<String> named = own.stream().filter(part -> part.startsWith(kind)).toList();
            List<String> otherNamed = other.stream().filter(part -> part.startsWith(kind)).toList();
            return !named.isEmpty() && !otherNamed.isEmpty() && Collections.disjoint(named, otherNamed);
        });
    }

    /** The numbers that the address starts with, "197 3" for "197/3 Trần Phú". Empty without them. */
    private static String houseNumber(List<String> parts) {
        String first = parts.isEmpty() ? "" : parts.getFirst();
        return Arrays.stream((first.startsWith("so ") ? first.substring(3) : first).split(" "))
                .takeWhile(word -> !word.isEmpty() && Character.isDigit(word.charAt(0)))
                .collect(Collectors.joining(" "));
    }

    private static boolean isApart(Double gap) {
        return gap != null && gap > SAME_DISTANCE_KM;
    }
}
