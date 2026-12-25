package com.geosearch.search.service;

import com.geosearch.geography.model.Agreement;
import com.geosearch.search.model.Score;
import com.geosearch.search.model.SearchResult;
import com.geosearch.search.service.NameComparison.Addition;
import com.geosearch.search.service.NameComparison.NamedStreet;
import com.geosearch.search.service.NameComparison.SameName;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Finds the places of the dataset that VietMap returned too, so that each place is in the list once. A VietMap result is
 * an own place when its name says nothing else, see {@link NameComparison}, and its location agrees as well. Results that
 * only VietMap has are never changed.
 */
final class DuplicateMerger {

    /**
     * @param address as it is in the file
     * @param names all of its names, because VietMap can have another one than the query. None when VietMap returned
     *         nothing that can be at its location
     * @param brands what many places of the dataset start their names with, and these too: "Nhà Thuốc Sao Mai"
     */
    record Own(SearchResult.Ranked ranked, String address, Location location, List<ReadPlace> names,
            List<PlaceName> brands) {

        /** "Sao Mai Trần Phú" tells where it is, as a street does. */
        private boolean isLabelled() {
            return !brands.isEmpty()
                    && names.stream().noneMatch(name -> brands.stream().anyMatch(name.name()::isJust));
        }

        private boolean isBranch() {
            return names.stream().anyMatch(name -> name.name().isBranch());
        }

        private boolean isAtTheAddressOf(Own other) {
            return address.equals(other.address)
                    && ranked.result().point().equals(other.ranked.result().point());
        }
    }

    record Line(SearchResult.Ranked ranked, Location location, ReadPlace read) {
    }

    /**
     * A place of the dataset after the merge.
     *
     * @param mostBefore how many of the remaining VietMap results VietMap put before this place, all of them when it
     *         did not return it
     */
    record Placed(SearchResult.Ranked ranked, int mostBefore) {
    }

    record Merged(List<Placed> dataset, List<SearchResult.Ranked> vietmap) {
    }

    /** A line of VietMap with the name of an own place. */
    private record Named(int line, Location location, SameName name) {

        private NamedStreet street() {
            return name.street();
        }

        /** Whether these are two places with one name, such as the shops of a chain. */
        private boolean isElsewhere(Named other) {
            // Streets at the same distance are those around one place.
            return location.isElsewhere(other.location) || line != other.line
                    && !street().isSame() && street() != NamedStreet.NONE && other.street() == street()
                    && location.distance(other.location) == Agreement.UNKNOWN;
        }
    }

    /** A line of VietMap that can be an own place. */
    private record Fit(int own, int line, SameName name, Double gap) {

        /** Which of its rooms is meant, a few metres do not tell. */
        private static final double BUILDING_KM = 0.05;
        private static final Comparator<Fit> BEST = Comparator.comparing(Fit::street)
                .thenComparing(Fit::name, SameName.FULLEST)
                .thenComparing(Fit::gap, Comparator.nullsLast(Comparator.naturalOrder()));

        private NamedStreet street() {
            return name.street();
        }

        private boolean isAsGoodAs(Fit other) {
            return BEST.compare(this, other) == 0 || name.isLabelled() && street() == other.street()
                    && SameName.FULLEST.compare(name, other.name) == 0 && isInOneBuildingWith(other);
        }

        private boolean isInOneBuildingWith(Fit other) {
            return gap != null && other.gap != null && Math.abs(gap - other.gap) < BUILDING_KM;
        }
    }

    private final List<Own> dataset;
    private final List<Line> vietmap;

    private DuplicateMerger(List<Own> dataset, List<Line> vietmap) {
        this.dataset = dataset;
        this.vietmap = vietmap;
    }

    static Merged merge(List<Own> dataset, List<Line> vietmap) {
        return new DuplicateMerger(dataset, vietmap).merged();
    }

    private Merged merged() {
        List<Fit> fits = IntStream.range(0, dataset.size()).mapToObj(this::fits).flatMap(List::stream).toList();
        List<Fit> joins = IntStream.range(0, vietmap.size())
                .mapToObj(line -> best(fits.stream().filter(fit -> fit.line == line).toList()))
                .flatMap(Optional::stream)
                .toList();

        List<SearchResult.Ranked> left = new ArrayList<>(vietmap.stream().map(Line::ranked).toList());
        joins.reversed().forEach(join -> left.remove(join.line));
        return new Merged(IntStream.range(0, dataset.size())
                .mapToObj(i -> placed(dataset.get(i).ranked, joins, joins.stream().filter(join -> join.own == i).toList()))
                .toList(), left);
    }

    /** @param ownJoins several when VietMap lists this place several times */
    private Placed placed(SearchResult.Ranked place, List<Fit> joins, List<Fit> ownJoins) {
        if (ownJoins.isEmpty()) {
            return new Placed(place, vietmap.size() - joins.size());
        }
        SearchResult twin = vietmap.get(Collections.min(ownJoins, Fit.BEST).line).ranked.result();
        // The query can fit the words of either source.
        Score score = Stream.concat(Stream.of(place), ownJoins.stream().map(join -> vietmap.get(join.line).ranked))
                .map(SearchResult.Ranked::score).min(Comparator.naturalOrder()).orElseThrow();
        int first = ownJoins.getFirst().line;
        long before = first - joins.stream().filter(join -> join.line < first).count();
        return new Placed(new SearchResult.Ranked(place.result().completedBy(twin), score), (int) before);
    }

    /** None when another own place fits as well, because nothing says which of the two it is. */
    private Optional<Fit> best(List<Fit> fits) {
        Optional<Fit> best = fits.stream().min(Fit.BEST);
        return best.filter(one -> fits.stream().noneMatch(fit -> fit != one && fit.isAsGoodAs(one)
                && (one.name.isLabelled() || !dataset.get(fit.own).isAtTheAddressOf(dataset.get(one.own)))));
    }

    private List<Fit> fits(int own) {
        Own place = dataset.get(own);
        Location location = place.location;
        // The lines elsewhere only tell whether it is a chain, and most places have none that can be here.
        if (vietmap.stream().noneMatch(line -> location.canBe(line.location) && nameIn(line, place).isPresent())) {
            return List.of();
        }
        List<Named> named = named(place);
        boolean isLandmark = named.stream().allMatch(one -> nameOf(one.line).isLandmark());
        boolean isChain = !isLandmark
                && named.stream().anyMatch(one -> named.stream().anyMatch(one::isElsewhere));
        // Another shop of the brand says nothing about a line with the whole name, such as "Abc Bến Bình Đông".
        List<Named> whole = named.stream().filter(one -> !one.name.isLabelled()).toList();
        boolean isWholeNameOfChain = isChain && whole.stream().anyMatch(one -> whole.stream().anyMatch(one::isElsewhere));
        List<Fit> fits = named.stream()
                .filter(one -> isAt(place, one, named, one.name.isLabelled() ? isChain : isWholeNameOfChain))
                .filter(one -> !isInAnyCity(place, one))
                .map(one -> new Fit(own, one.line, one.name, location.gap(one.location)))
                .toList();
        if (fits.isEmpty() || isLandmark) {
            return fits;
        }
        // The other lines of a chain, and those with the very same name or on another street, are other shops.
        Fit best = Collections.min(fits, Fit.BEST);
        return fits.stream()
                .filter(fit -> fit == best || fit.street() == NamedStreet.SAME_HOUSE
                        || !isChain && !nameOf(fit.line).isJust(nameOf(best.line))
                                && !(best.street().isSame() && fit.street() == NamedStreet.UNKNOWN))
                .toList();
    }

    /** A shop of a chain without an address or a distance. */
    private boolean isInAnyCity(Own place, Named one) {
        return place.address.isBlank() && place.location.gap(one.location) == null
                && (!place.brands.isEmpty() || isInAnotherWard(nameOf(one.line).brand(), one.location));
    }

    /**
     * Whether a company or a kind can be left out of a name: "Abc Sao Mai" is "Sao Mai", but "Greenmed Linh Đàm" is not
     * the "Nhà Thuốc Linh Đàm". The places of the dataset tell what the brand is. Without them VietMap has to know it in
     * another ward, because a building is only in one.
     */
    private boolean canBeLeftOut(Addition addition, Own place, Location location) {
        if (!addition.isCompany()) {
            return place.brands.stream()
                    .anyMatch(brand -> brand.part(brand.lengthOfKind(), brand.size()).isJust(addition.name()))
                    || addition.name().hasForeignWord()
                            && vietmap.stream().anyMatch(line -> line.read.name().hasAt(0, addition.words())
                            && location.ward(line.location) == Agreement.DIFFERENT);
        }
        return place.brands.isEmpty() ? isInAnotherWard(addition.words(), location)
                : place.brands.stream().anyMatch(brand -> brand.hasOneOf(List.of(addition.name())));
    }

    private boolean isInAnotherWard(PlaceName words, Location location) {
        return vietmap.stream().anyMatch(line -> line.read.name().hasOneOf(List.of(words))
                && location.ward(line.location) == Agreement.DIFFERENT);
    }

    private PlaceName nameOf(int line) {
        return vietmap.get(line).read.name();
    }

    private List<Named> named(Own place) {
        List<Named> named = new ArrayList<>();
        for (int i = 0; i < vietmap.size(); i++) {
            Line line = vietmap.get(i);
            if (place.location.province(line.location) != Agreement.DIFFERENT) {
                int index = i;
                nameIn(line, place).ifPresent(name -> named.add(new Named(index, line.location, name)));
            }
        }
        return named;
    }

    private Optional<SameName> nameIn(Line line, Own place) {
        return place.names.stream().map(name -> NameComparison.of(name, line.read, place.brands))
                .flatMap(Optional::stream)
                .filter(name -> name.addition() == null || canBeLeftOut(name.addition(), place, line.location))
                .min(SameName.CLEAREST);
    }

    /**
     * Whether a line with the name of the own place is at its location too. The wards along a street are often confused,
     * so on the same street the distance is enough, for a chain only at the same house. A chain has its name at many
     * places of a ward and at any distance.
     */
    private static boolean isAt(Own own, Named line, List<Named> named, boolean isChain) {
        Location place = own.location;
        Location other = line.location;
        Agreement ward = place.ward(other);
        Agreement distance = place.distance(other);
        boolean isOnStreet = line.street().isSame();
        if (distance == Agreement.DIFFERENT || line.street() == NamedStreet.OTHER
                || line.name.isLabelled() && !((isChain || !own.brands.isEmpty() || own.isBranch()) && isOnStreet)) {
            return false;
        }
        if (distance == Agreement.SAME) {
            return ward == Agreement.DIFFERENT ? (isChain ? line.street() == NamedStreet.SAME_HOUSE : isOnStreet)
                    : !isChain || line.street() != NamedStreet.UNKNOWN;
        }
        boolean isHere = ward == Agreement.SAME || ward == Agreement.UNKNOWN && isInOneWard(place, line, named);
        return isHere && (isOnStreet || own.isLabelled() && place.gap(other) != null
                || !isChain && place.province(other) == Agreement.SAME);
    }

    /** Whether VietMap knows this name, or this name on this street, in only one ward where the place can be. */
    private static boolean isInOneWard(Location place, Named line, List<Named> named) {
        return named.stream()
                .filter(other -> place.canBe(other.location))
                .filter(other -> !line.street().isSame() || other.street().isSame())
                .noneMatch(other -> line.location.ward(other.location) == Agreement.DIFFERENT);
    }
}
