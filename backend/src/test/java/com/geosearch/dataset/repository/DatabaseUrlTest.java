package com.geosearch.dataset.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.geosearch.common.config.InvalidSettingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DatabaseUrlTest {

    @Test
    void takesAJdbcUrlAsItIs() {
        DatabaseUrl url = DatabaseUrl.parse("jdbc:h2:mem:shop");

        assertThat(url).extracting(DatabaseUrl::jdbcUrl, DatabaseUrl::user, DatabaseUrl::password)
                .containsExactly("jdbc:h2:mem:shop", null, null);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ' ', nullValues = "-", value = {
            "postgresql://db/shop jdbc:postgresql://db/shop - -",
            "postgres://u@db:6432/shop jdbc:postgresql://db:6432/shop u -",
            "postgresql://u:secret@db_1:5432/shop?sslmode=require jdbc:postgresql://db_1:5432/shop?sslmode=require u secret",
            "postgresql://u:p%40ss%3Aw%23rd+1@db/shop jdbc:postgresql://db/shop u p@ss:w#rd+1",
            "postgresql://a%3Ab:x@db/shop jdbc:postgresql://db/shop a:b x",
            "postgresql://u:x@db1:5432,db2:5432/shop jdbc:postgresql://db1:5432,db2:5432/shop u x",
            "postgresql://u:x@[::1]:5432/shop jdbc:postgresql://[::1]:5432/shop u x",
            "postgresql://db jdbc:postgresql://db/ - -",
    })
    void readsTheAddressAndTheAccountOfAPostgresUrl(String given, String jdbc, String user, String password) {
        DatabaseUrl url = DatabaseUrl.parse(given);

        assertThat(url.jdbcUrl()).isEqualTo(jdbc);
        assertThat(url.user()).isEqualTo(user);
        assertThat(url.password()).isEqualTo(password);
    }

    @ParameterizedTest
    @ValueSource(strings = {"mysql://u:secret@db/shop", "postgresql://u:secret with spaces@db/shop",
            "postgresql://u:secret#1@db/shop", "postgresql:///shop", "postgresql://u:secret@/shop"})
    void refusesWhatItCannotReadWithoutShowingIt(String url) {
        assertThatThrownBy(() -> DatabaseUrl.parse(url))
                .isInstanceOfSatisfying(InvalidSettingException.class,
                        e -> assertThat(e.variable()).isEqualTo("GEOSEARCH_DATABASE_URL"))
                .hasMessageNotContaining("secret")
                .hasNoCause();
    }

    @Test
    void hidesPasswordsInLogs() {
        assertThat(DatabaseUrl.parse("jdbc:postgresql://db/shop?user=u&password=secret&ssl=true").redacted())
                .doesNotContain("secret").contains("ssl=true");
        assertThat(DatabaseUrl.parse("jdbc:mysql://u:secret@db/shop").redacted()).doesNotContain("secret");
        assertThat(DatabaseUrl.parse("jdbc:mysql://u:sec/r@et@db/shop").redacted()).isEqualTo("jdbc:mysql://***@db/shop");
        assertThat(DatabaseUrl.parse("postgresql://u:secret@db/shop").toString()).doesNotContain("secret");
        assertThat(DatabaseUrl.parse("jdbc:oracle:thin:scott/secret@//db:1521/ORCL").redacted())
                .isEqualTo("jdbc:oracle:thin:***@//db:1521/ORCL");
        assertThat(DatabaseUrl.parse("jdbc:sqlserver://db;user=sa;password={sec;ret};encrypt=true").redacted())
                .isEqualTo("jdbc:sqlserver://db;user=sa;password=***;encrypt=true");
    }

    @Test
    void hidesPasswordsInTheMessagesOfDrivers() {
        DatabaseUrl url = DatabaseUrl.parse("jdbc:mysql://db/shop?user=u&password=s3cret");

        assertThat(url.redact("No suitable driver found for " + url.jdbcUrl())).doesNotContain("s3cret");
        assertThat(DatabaseUrl.parse("postgresql://u:s3cret@db/shop").redact("Login s3cret failed"))
                .isEqualTo("Login *** failed");
        assertThat(url.redact(null)).isEmpty();
    }
}
