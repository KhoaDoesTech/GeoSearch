package com.geosearch.cli.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import org.junit.jupiter.api.Test;

class ProgramTest {

    @Test
    void aJarOnItsOwnIsCalledWithJava() {
        assertThat(Program.nameFor("target/geosearch.jar")).isEqualTo("java -jar target/geosearch.jar");
        assertThat(Program.nameFor("C:\\My Apps\\geosearch.jar")).isEqualTo("java -jar \"C:\\My Apps\\geosearch.jar\"");
    }

    @Test
    void aContainerHasTheCommand() {
        assertThat(Program.nameFor("/app/app.jar" + File.pathSeparator + "/app/lib/a.jar")).isEqualTo("geosearch");
    }
}
