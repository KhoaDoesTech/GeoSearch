package com.geosearch.cli.support;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** The data files that arguments name. */
public final class DataFiles {

    private static final String STANDARD_INPUT = "-";

    /** @param name for messages */
    public record DataFile(String name, Path path) {
    }

    private DataFiles() {
    }

    /**
     * @param folder that relative paths start from
     * @throws CommandFailedException when one cannot be read, which names all of these
     */
    public static List<DataFile> of(List<String> arguments, Path folder) {
        List<DataFile> files = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (String argument : arguments) {
            try {
                List<DataFile> found = argument.equals(STANDARD_INPUT)
                        ? List.of(standardInput())
                        : find(argument, folder);
                for (DataFile file : found) {
                    // Named twice, such as by its name and by *.csv.
                    if (files.stream().anyMatch(known -> known.path().equals(file.path()))) {
                        continue;
                    }
                    if (Files.isRegularFile(file.path()) && Files.isReadable(file.path())) {
                        files.add(file);
                    } else {
                        problems.add(problem(file));
                    }
                }
            } catch (IOException | InvalidPathException e) {
                problems.add(argument + " cannot be read");
            }
        }
        if (!problems.isEmpty()) {
            throw new CommandFailedException(String.join(System.lineSeparator(), problems));
        }
        return files;
    }

    /** With * and ? as in "exports/*.csv", which the shells of Windows leave to the program. */
    private static List<DataFile> find(String argument, Path folder) throws IOException {
        int name = Math.max(argument.lastIndexOf('/'), argument.lastIndexOf(folder.getFileSystem().getSeparator())) + 1;
        String pattern = argument.substring(name);
        if (!pattern.contains("*") && !pattern.contains("?")) {
            return List.of(new DataFile(argument, folder.resolve(argument)));
        }
        List<DataFile> files = new ArrayList<>();
        Path parent = folder.resolve(argument.substring(0, name));
        if (Files.isDirectory(parent)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(parent, pattern)) {
                entries.forEach(entry -> files.add(
                        new DataFile(argument.substring(0, name) + entry.getFileName(), entry)));
            }
        }
        if (files.isEmpty()) {
            throw new CommandFailedException("No file matches " + argument);
        }
        files.sort((first, second) -> first.name().compareTo(second.name()));
        return files;
    }

    /** Kept in a file, because it is read more than once: its size is sent before its content. */
    private static DataFile standardInput() throws IOException {
        Path copy = Files.createTempFile("geosearch-", ".tmp");
        copy.toFile().deleteOnExit();
        try (InputStream in = new FileInputStream(FileDescriptor.in)) {
            Files.copy(in, copy, StandardCopyOption.REPLACE_EXISTING);
        }
        return new DataFile("standard input", copy);
    }

    private static String problem(DataFile file) {
        if (Files.isDirectory(file.path())) {
            return file.name() + " is a folder. Name its files, for example " + file.name() + "/*.csv";
        }
        return file.name() + (Files.exists(file.path()) ? " cannot be read" : " does not exist");
    }
}
