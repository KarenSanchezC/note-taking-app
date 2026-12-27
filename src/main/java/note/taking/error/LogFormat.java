package note.taking.error;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LogFormat {

    private static final Pattern NOTE_PATH = Pattern.compile("^/api/notes/([^/]+)/?$");
    private static final long MB = 1024 * 1024;

    private LogFormat() {
    }

    public static String who() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String name = (auth == null || auth instanceof AnonymousAuthenticationToken || !auth.isAuthenticated())
                ? "anonymous"
                : auth.getName();
        return "User \"" + name + "\"";
    }

    public static String action(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();

        Matcher note = NOTE_PATH.matcher(path);
        if (note.matches()) {
            String id = "note \"" + note.group(1) + "\"";
            return switch (method) {
                case "GET" -> "read " + id;
                case "PUT" -> "update " + id;
                case "DELETE" -> "delete " + id;
                default -> "call " + method + " " + path;
            };
        }
        return switch (method + " " + stripTrailingSlash(path)) {
            case "POST /api/notes" -> "create a note";
            case "GET /api/notes" -> "list notes";
            case "POST /api/auth/register" -> "register";
            case "POST /api/auth/login" -> "log in";
            default -> "call " + method + " " + path;
        };
    }

    public static String megabytes(long bytes) {
        double mb = (double) bytes / MB;
        return (mb == Math.floor(mb)
                ? String.format(Locale.ROOT, "%.0f", mb)
                : String.format(Locale.ROOT, "%.1f", mb)) + " MB";
    }

    public static String[] sizeVersusLimit(long actual, long limit) {
        String a = megabytes(actual);
        String l = megabytes(limit);
        if (a.equals(l) || a.equals(String.format(Locale.ROOT, "%.1f MB", (double) limit / MB))) {
            return new String[]{String.format(Locale.ROOT, "%,d bytes", actual), String.format(Locale.ROOT, "%,d bytes", limit)};
        }
        return new String[]{a, l};
    }

    private static String stripTrailingSlash(String path) {
        return path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }
}
