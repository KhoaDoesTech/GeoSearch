package com.geosearch.dataset.repository;

import com.geosearch.common.config.InvalidSettingException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * A database address in one text, with the user and the password in it, as hosting providers give it:
 * {@code postgresql://user:password@host:5432/database?sslmode=require}. A JDBC URL is taken as it is.
 */
record DatabaseUrl(String jdbcUrl, String user, String password) {

    private static final String VARIABLE = "GEOSEARCH_DATABASE_URL";
    private static final String CANNOT_BE_READ = "The database URL cannot be read. Percent-encode special characters "
            + "of the user name and password, for example %40 for @, %23 for # and %2F for /";
    /** One or several "host" or "host:port", a host of IPv6 in brackets. */
    private static final Pattern HOSTS =
            Pattern.compile("(\\[[^\\]]+]|[^\\[\\]:,@]+)(:\\d+)?(,(\\[[^\\]]+]|[^\\[\\]:,@]+)(:\\d+)?)*");
    /**
     * The places of a password in a URL: "password=...", "//user:password@" and Oracle's "user/password@". Up to the last
     * "@", because a password that was not encoded can hold "/" and "@".
     */
    private static final Pattern PASSWORD_PARAMETER = Pattern.compile("(?i)((?:password|pwd)=)(\\{[^}]*}|[^&;]*)");
    private static final Pattern AUTHORITY_CREDENTIALS = Pattern.compile("//\\S*@");
    private static final Pattern ORACLE_CREDENTIALS = Pattern.compile("(?i)(jdbc:oracle:\\w+:)\\S+@");

    static DatabaseUrl parse(String url) {
        if (url.startsWith("jdbc:")) {
            return new DatabaseUrl(url, null, null);
        }
        if (!url.startsWith("postgresql://") && !url.startsWith("postgres://")) {
            throw new InvalidSettingException(VARIABLE, "The database URL must start with postgresql:// or jdbc:");
        }
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            // Not the message of the exception, which holds the password.
            throw new InvalidSettingException(VARIABLE, CANNOT_BE_READ);
        }
        // Read by hand: URI finds no host in names with "_", which Docker allows, or in a list of hosts.
        String authority = uri.getRawAuthority();
        String hosts = authority == null ? "" : authority.substring(authority.lastIndexOf('@') + 1);
        if (!HOSTS.matcher(hosts).matches() || uri.getRawFragment() != null) {
            throw new InvalidSettingException(VARIABLE, CANNOT_BE_READ);
        }
        String user = null;
        String password = null;
        if (authority.indexOf('@') >= 0) {
            // Split before decoding, so that an encoded ":" or "@" stays part of the name or the password.
            String credentials = authority.substring(0, authority.lastIndexOf('@'));
            int colon = credentials.indexOf(':');
            user = decode(colon < 0 ? credentials : credentials.substring(0, colon));
            password = colon < 0 ? null : decode(credentials.substring(colon + 1));
        }
        String path = uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
        return new DatabaseUrl("jdbc:postgresql://" + hosts + path + query, user, password);
    }

    /** Percent-decoding of a URL, where "+" stays "+". */
    private static String decode(String text) {
        return URLDecoder.decode(text.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    /** The JDBC URL without passwords, for logs. */
    String redacted() {
        return withoutPasswords(jdbcUrl);
    }

    /** A message of a driver, which can repeat the URL or the password, without them. */
    String redact(String message) {
        if (message == null) {
            return "";
        }
        String text = message.replace(jdbcUrl, redacted());
        if (password != null && !password.isEmpty()) {
            text = text.replace(password, "***");
        }
        return withoutPasswords(text);
    }

    private static String withoutPasswords(String text) {
        String result = PASSWORD_PARAMETER.matcher(text).replaceAll("$1***");
        result = ORACLE_CREDENTIALS.matcher(result).replaceAll("$1***@");
        return AUTHORITY_CREDENTIALS.matcher(result).replaceAll("//***@");
    }

    @Override
    public String toString() {
        return redacted();
    }
}
