/*
 * In-Game Account Switcher is a mod for Minecraft that allows you to change your logged in account in-game, without restarting Minecraft.
 * Copyright (C) 2015-2022 The_Fireplace
 * Copyright (C) 2021-2026 VidTu
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>
 */

package ru.vidtu.ias.screen;

//? if >=26.3 {
//?} else {
/*import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;*/
//?}
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFileChooser;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.FileDialog;
import java.awt.Frame;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/**
 * OS file dialogs for cookie import.
 * <p>
 * When the game JVM is initialized in AWT headless mode (for example under LWJGL),
 * {@link #pickFilesExternal} launches a minimal JDK-only child JVM running
 * {@link FilePickerMain} with {@code -Djava.awt.headless=false} so native/Swing
 * file dialogs can still open. No shell is invoked and no user-supplied commands are executed.
 *
 * @author VidTu
 */
final class CookieFileDialogs {
    /**
     * Logger for this class.
     */
    private static final Logger LOGGER = LoggerFactory.getLogger("IAS/CookieFileDialogs");

    /**
     * Relative path of the picker class file inside the extracted classpath directory.
     */
    private static final String PICKER_CLASS = FilePickerMain.class.getName().replace('.', '/') + ".class";

    /**
     * Temporary directory with the extracted picker class, {@code null} if not extracted yet.
     */
    @Nullable
    private static Path pickerDir;

    /**
     * An instance of this class cannot be created.
     */
    private CookieFileDialogs() {
        throw new AssertionError("No instances.");
    }

    /**
     * Opens a native file-open dialog.
     *
     * @param title     Dialog title
     * @param startPath Optional starting file or directory
     * @return Selected absolute path, or {@code null} if cancelled
     */
    @Nullable
    static String pickFile(@Nullable String title, @Nullable String startPath) throws Exception {
        List<String> files = pickFiles(title, startPath, null, "All Files", false);
        return files.isEmpty() ? null : files.get(0);
    }

    /**
     * Opens a native multi-file-open dialog for cookie imports.
     *
     * @param title     Dialog title
     * @param startPath Optional starting file or directory
     * @return Selected absolute paths, or an empty list if cancelled
     */
    static List<String> pickCookieFiles(@Nullable String title, @Nullable String startPath) throws Exception {
        return pickFiles(title, startPath, null, "All Files", true);
    }

    /**
     * Opens a native multi-file-open dialog for token imports.
     *
     * @param title     Dialog title
     * @param startPath Optional starting file or directory
     * @return Selected absolute paths, or an empty list if cancelled
     */
    static List<String> pickTokenFiles(@Nullable String title, @Nullable String startPath) throws Exception {
        return pickFiles(title, startPath, new String[]{"*.txt"}, "Text Files", true);
    }

    /**
     * Opens a native PNG file-open dialog for skin uploads.
     *
     * @param title     Dialog title
     * @param startPath Optional starting file or directory
     * @return Selected absolute path, or {@code null} if cancelled
     */
    @Nullable
    static String pickPngFile(@Nullable String title, @Nullable String startPath) throws Exception {
        List<String> files = pickFiles(title, startPath, new String[]{"*.png"}, "PNG Files", false);
        return files.isEmpty() ? null : files.get(0);
    }

    private static List<String> pickFiles(@Nullable String title, @Nullable String startPath, @Nullable String[] filters,
            @Nullable String filterDescription, boolean multiple) throws Exception {
        // Java caches the headless state when AWT is first initialized, and it can't be reset at runtime.
        // The picker in a separate JVM isn't affected by that, so it still gives the real OS file browser.
        if (isHeadless()) {
            List<String> external = pickFilesExternal(title, startPath, filters, filterDescription, multiple);
            if (external != null) {
                return external;
            }
        }
        //? if >=26.3 {
        return pickFilesAwt(title, startPath, filters, filterDescription, multiple);
        //?} else {
        /*List<String> tiny = pickFilesTiny(title, startPath, filters, filterDescription, multiple);
        if (tiny != null) {
            return tiny;
        }
        return pickFilesAwt(title, startPath, filters, filterDescription, multiple);*/
        //?}
    }

    //? if >=26.3 {
    //?} else {
    /*@Nullable
    private static List<String> pickFilesTiny(@Nullable String title, @Nullable String startPath, @Nullable String[] filters,
            @Nullable String filterDescription, boolean multiple) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer patterns = null;
            if (filters != null && filters.length > 0) {
                patterns = stack.mallocPointer(filters.length);
                for (String filter : filters) {
                    patterns.put(stack.UTF8(filter));
                }
                patterns.flip();
            }
            String selected = TinyFileDialogs.tinyfd_openFileDialog(title, defaultPath(startPath), patterns, filterDescription, multiple);
            if (selected == null || selected.isBlank()) {
                return List.of();
            }
            return splitTinySelection(selected);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static List<String> splitTinySelection(String selected) {
        String[] parts = selected.split("\\|");
        List<String> files = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (!part.isBlank()) {
                files.add(new File(part).getAbsolutePath());
            }
        }
        return files;
    }*/
    //?}

    /**
     * Runs a blocking file dialog on its own thread, so it doesn't block {@link ru.vidtu.ias.IAS#executor()},
     * which other account actions depend on while the (separate process) dialog is still open.
     *
     * @param task Task to run
     */
    static void runAsync(Runnable task) {
        Thread thread = new Thread(task, "IAS/FileDialog");
        thread.setDaemon(true);
        thread.start();
    }

    private static boolean isHeadless() {
        try {
            return java.awt.GraphicsEnvironment.isHeadless();
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Opens the AWT file dialog in a separate JVM with {@code java.awt.headless=false}.
     *
     * @return Selected absolute paths (empty if cancelled), or {@code null} if the dialog couldn't be shown
     */
    @Nullable
    private static List<String> pickFilesExternal(@Nullable String title, @Nullable String startPath, @Nullable String[] filters,
            @Nullable String filterDescription, boolean multiple) {
        Process process = null;
        Writer stdin = null;
        try {
            Path classes = pickerClasspath();
            String exe = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "javaw.exe" : "java";
            Path java = Path.of(System.getProperty("java.home"), "bin", exe);
            if (!Files.isRegularFile(java)) {
                java = Path.of(System.getProperty("java.home"), "bin", "java" + (exe.endsWith(".exe") ? ".exe" : ""));
            }

            ProcessBuilder builder = new ProcessBuilder(java.toString(),
                    "-Djava.awt.headless=false",
                    "-Dfile.encoding=UTF-8",
                    "-Xmx64M",
                    "-cp", classes.toString(),
                    FilePickerMain.class.getName());
            // Environment-provided options are applied after ours and could force headless mode again.
            builder.environment().remove("JAVA_TOOL_OPTIONS");
            builder.environment().remove("_JAVA_OPTIONS");
            builder.environment().remove("JDK_JAVA_OPTIONS");
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            process = builder.start();

            // Keep stdin open until the picker is done, the picker exits when it's closed (the game quit).
            stdin = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
            stdin.write(singleLine(title) + "\n");
            stdin.write(singleLine(startPath) + "\n");
            stdin.write((multiple ? "1" : "0") + "\n");
            stdin.write((filters != null ? String.join(",", filters) : "") + "\n");
            stdin.write(singleLine(filterDescription) + "\n");
            stdin.flush();

            List<String> selected = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith(FilePickerMain.RESULT_PREFIX)) {
                        String path = line.substring(FilePickerMain.RESULT_PREFIX.length());
                        if (!path.isEmpty()) {
                            selected.add(path);
                        }
                    }
                }
            }
            int code = process.waitFor();
            if (code != 0) {
                LOGGER.warn("IAS: External file dialog exited with code {}.", code);
                return null;
            }
            return selected;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Throwable t) {
            LOGGER.warn("IAS: Unable to open the file dialog in a separate process.", t);
            return null;
        } finally {
            if (stdin != null) {
                try {
                    stdin.close();
                } catch (IOException ignored) {
                }
            }
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private static String singleLine(@Nullable String value) {
        return value == null ? "" : value.replace('\r', ' ').replace('\n', ' ');
    }

    /**
     * Extracts {@link FilePickerMain} from the mod into a temporary directory so a separate JVM can run it.
     * Extracting works for every loader, unlike locating the mod jar.
     */
    private static synchronized Path pickerClasspath() throws IOException {
        if (pickerDir != null && Files.isRegularFile(pickerDir.resolve(PICKER_CLASS))) {
            return pickerDir;
        }
        Path dir = Files.createTempDirectory("ias-file-picker");
        dir.toFile().deleteOnExit();
        Path target = dir.resolve(PICKER_CLASS);
        Files.createDirectories(target.getParent());
        try (InputStream in = FilePickerMain.class.getResourceAsStream("FilePickerMain.class")) {
            if (in == null) {
                throw new FileNotFoundException("FilePickerMain.class");
            }
            Files.copy(in, target);
        }
        // Deletion hooks run longest path first, so children are removed before their parents.
        Path current = dir;
        for (Path part : dir.relativize(target)) {
            current = current.resolve(part);
            current.toFile().deleteOnExit();
        }
        pickerDir = dir;
        return dir;
    }

    private static List<String> pickFilesAwt(@Nullable String title, @Nullable String startPath, @Nullable String[] filters,
            @Nullable String filterDescription, boolean multiple) throws Exception {
        AtomicReference<List<String>> result = new AtomicReference<>(List.of());
        AtomicReference<Throwable> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(pickFilesAwtDialog(title, startPath, filters, multiple));
            } catch (Throwable t) {
                LOGGER.warn("IAS: Native file dialog failed; falling back to Swing file chooser.", t);
                try {
                    result.set(pickFilesSwing(title, startPath, filters, filterDescription, multiple));
                } catch (Throwable fallbackFailure) {
                    fallbackFailure.addSuppressed(t);
                    failure.set(fallbackFailure);
                }
            }
        });
        if (failure.get() != null) {
            throw new Exception("Unable to open file browser.", failure.get());
        }
        return result.get();
    }

    private static List<String> pickFilesAwtDialog(@Nullable String title, @Nullable String startPath,
            @Nullable String[] filters, boolean multiple) {
        Frame frame = new Frame();
        frame.setAlwaysOnTop(true);
        FileDialog dialog = new FileDialog(frame, title, FileDialog.LOAD);
        try {
            dialog.setAlwaysOnTop(true);
            dialog.setMultipleMode(multiple);
            if (filters != null && filters.length > 0) {
                dialog.setFilenameFilter(filenameFilter(filters));
                dialog.setFile(filters[0]);
            }

            String normalized = defaultPath(startPath);
            if (normalized != null && !normalized.isBlank()) {
                File file = new File(normalized);
                File parent = file.isDirectory() ? file : file.getParentFile();
                if (parent != null && parent.isDirectory()) {
                    dialog.setDirectory(parent.getAbsolutePath());
                }
                if (file.isFile()) {
                    dialog.setFile(file.getName());
                }
            }
            dialog.setVisible(true);

            if (multiple) {
                File[] files = dialog.getFiles();
                List<String> selected = new ArrayList<>(files.length);
                for (File file : files) {
                    if (file != null) {
                        selected.add(file.getAbsolutePath());
                    }
                }
                return selected;
            }

            String directory = dialog.getDirectory();
            String name = dialog.getFile();
            if (directory != null && name != null) {
                return List.of(new File(directory, name).getAbsolutePath());
            }
            return List.of();
        } finally {
            try {
                dialog.dispose();
            } catch (Throwable ignored) {
            }
            try {
                frame.dispose();
            } catch (Throwable ignored) {
            }
        }
    }

    private static List<String> pickFilesSwing(@Nullable String title, @Nullable String startPath, @Nullable String[] filters,
            @Nullable String filterDescription, boolean multiple) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(title != null ? title : "Open");
        chooser.setMultiSelectionEnabled(multiple);
        if (filters != null && filters.length > 0) {
            List<String> extensions = new ArrayList<>(filters.length);
            for (String filter : filters) {
                if (filter.startsWith("*.")) {
                    extensions.add(filter.substring(2));
                }
            }
            if (!extensions.isEmpty()) {
                chooser.setFileFilter(new FileNameExtensionFilter(
                        filterDescription != null ? filterDescription : "Files",
                        extensions.toArray(new String[0])));
            }
        }

        String normalized = defaultPath(startPath);
        if (normalized != null && !normalized.isBlank()) {
            File file = new File(normalized);
            File parent = file.isDirectory() ? file : file.getParentFile();
            if (parent != null && parent.isDirectory()) {
                chooser.setCurrentDirectory(parent);
            }
            if (file.isFile()) {
                chooser.setSelectedFile(file);
            }
        }

        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) {
            return List.of();
        }
        if (multiple) {
            File[] files = chooser.getSelectedFiles();
            List<String> selected = new ArrayList<>(files.length);
            for (File file : files) {
                if (file != null) {
                    selected.add(file.getAbsolutePath());
                }
            }
            if (selected.isEmpty() && chooser.getSelectedFile() != null) {
                selected.add(chooser.getSelectedFile().getAbsolutePath());
            }
            return selected;
        }
        File selected = chooser.getSelectedFile();
        return selected != null ? List.of(selected.getAbsolutePath()) : List.of();
    }

    @Nullable
    private static String defaultPath(@Nullable String startPath) {
        if (startPath == null || startPath.isBlank()) {
            return null;
        }
        startPath = startPath.strip();
        if (startPath.length() >= 2 && startPath.charAt(0) == '"' && startPath.charAt(startPath.length() - 1) == '"') {
            startPath = startPath.substring(1, startPath.length() - 1).strip();
        }
        return startPath;
    }

    private static FilenameFilter filenameFilter(String[] filters) {
        return (dir, name) -> {
            String lower = name.toLowerCase();
            for (String filter : filters) {
                String normalized = filter.toLowerCase();
                if (normalized.startsWith("*.")) {
                    if (lower.endsWith(normalized.substring(1))) {
                        return true;
                    }
                } else if (lower.equals(normalized)) {
                    return true;
                }
            }
            return false;
        };
    }
}
