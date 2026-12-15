package com.example.myapplication.data.remote;

import android.content.Context;
import com.example.myapplication.util.NetworkUtils;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/**
 * Classifies network, timeout, HTTP, and database failures into calm, non-technical messages.
 * Never exposes server URLs, stack traces, or raw SQL errors to shop staff.
 */
public final class ApiErrorClassifier {
    public static final String CONNECTION_UNAVAILABLE_PREFIX = "CONNECTION_UNAVAILABLE:";
    public static final String TITLE_CONNECTION_UNAVAILABLE = "Connection temporarily unavailable";
    public static final String BODY_DATA_SAFE = "Your data is safe. Check your internet connection and try again.";

    public enum ErrorKind {
        NO_INTERNET,
        TIMEOUT,
        SERVER_UNAVAILABLE,
        AUTH_ERROR,
        CONFLICT,
        VALIDATION,
        UNKNOWN
    }

    private ApiErrorClassifier() {}

    public static ErrorKind classifyThrowable(Context context, Throwable t) {
        if (!NetworkUtils.isOnline(context)) {
            return ErrorKind.NO_INTERNET;
        }
        if (t instanceof SocketTimeoutException) {
            return ErrorKind.TIMEOUT;
        }
        if (t instanceof UnknownHostException || t instanceof ConnectException || t instanceof IOException) {
            return ErrorKind.SERVER_UNAVAILABLE;
        }
        return ErrorKind.UNKNOWN;
    }

    public static ErrorKind classifyHttpCode(int code) {
        if (code == 401 || code == 403) return ErrorKind.AUTH_ERROR;
        if (code == 409) return ErrorKind.CONFLICT;
        if (code == 502 || code == 503 || code == 504 || code == 500) return ErrorKind.SERVER_UNAVAILABLE;
        if (code >= 400 && code < 500) return ErrorKind.VALIDATION;
        return ErrorKind.UNKNOWN;
    }

    public static boolean isServerUnavailableCode(int code) {
        return code == 500 || code == 502 || code == 503 || code == 504;
    }

    public static String toFriendlyMessage(Context context, Throwable t) {
        ErrorKind kind = classifyThrowable(context, t);
        if (kind == ErrorKind.NO_INTERNET
                || kind == ErrorKind.TIMEOUT
                || kind == ErrorKind.SERVER_UNAVAILABLE) {
            return CONNECTION_UNAVAILABLE_PREFIX + TITLE_CONNECTION_UNAVAILABLE + "\n" + BODY_DATA_SAFE;
        }
        return "Request could not be completed right now. Please try again.";
    }

    public static boolean isConnectionUnavailableMessage(String msg) {
        return msg != null && msg.startsWith(CONNECTION_UNAVAILABLE_PREFIX);
    }

    public static String stripPrefix(String msg) {
        if (msg == null) return "";
        if (msg.startsWith(CONNECTION_UNAVAILABLE_PREFIX)) {
            return msg.substring(CONNECTION_UNAVAILABLE_PREFIX.length()).trim();
        }
        return msg;
    }
}
