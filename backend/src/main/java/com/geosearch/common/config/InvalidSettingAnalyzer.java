package com.geosearch.common.config;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Shows a wrong setting as Spring Boot shows those that it checks itself. */
class InvalidSettingAnalyzer extends AbstractFailureAnalyzer<InvalidSettingException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, InvalidSettingException cause) {
        return new FailureAnalysis(cause.variable() + ": " + cause.getMessage(),
                "Correct " + cause.variable() + " in .env or in the environment. The command \"check\" tests all settings.",
                cause);
    }
}
