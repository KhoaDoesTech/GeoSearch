package com.geosearch.place.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GeoPointTest {

    @Test
    void parsesLatAndLng() {
        assertThat(GeoPoint.parse(" 10.5 , 105.25 ")).contains(new GeoPoint(10.5, 105.25));
        assertThat(GeoPoint.parse("-90,180")).contains(new GeoPoint(-90, 180));
    }

    @ParameterizedTest
    @ValueSource(strings = {"105.25,10.5", " 105.25 , 10.5 "})
    void readsTheLongitudeFirstWhenItCannotBeALatitude(String text) {
        assertThat(GeoPoint.parse(text)).contains(new GeoPoint(10.5, 105.25));
        assertThat(GeoPoint.isSwapped(text)).isTrue();
        assertThat(GeoPoint.isSwapped("10.5,105.25")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"10,5;105,25", "10.5;105.25", " 105,25 ; 10,5 ", "(10.5,105.25)", " ( 105.25, 10.5 ) ", "[105.25; 10.5]",
            "\u00a010.5,\u00a0105.25", "+10.50,105.250"})
    void readsDecimalCommasBracketsAndSpaces(String text) {
        assertThat(GeoPoint.parse(text)).contains(new GeoPoint(10.5, 105.25));
    }

    @Test
    void isWrittenWithoutAnExponent() {
        assertThat(new GeoPoint(0.00001, 106).toString()).isEqualTo("0.00001,106");
        assertThat(GeoPoint.parse(new GeoPoint(-10.5, 105.25).toString())).contains(new GeoPoint(-10.5, 105.25));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "10.5", "10.5,", "abc,105", "10,105,3", "90.1,105", "105,-90.1", "10,181", "181,10", "NaN,105", "Infinity,105",
            "10;105;3", "10.5,3;105", ";105", "10,5,105,25", "10,,105", "10° N,105° E",
            "1e1,105", "0x1p3,106", "10f,105", "10.5d,105", " ,105", "١٠,١٠٥"})
    void rejectsInvalidText(String text) {
        assertThat(GeoPoint.parse(text)).isEmpty();
    }

    @Test
    void measuresDistanceInKilometers() {
        GeoPoint hanoi = new GeoPoint(21.0285, 105.8542);

        assertThat(hanoi.distanceKmTo(new GeoPoint(10.7769, 106.7009))).isCloseTo(1143, within(5.0));
        assertThat(hanoi.distanceKmTo(hanoi)).isZero();
    }
}
