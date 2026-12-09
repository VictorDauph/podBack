package com.pod.back.printful.exception;

public class PrintfulApiException extends RuntimeException {

    private final int httpStatus;
    private final Integer printfulCode;
    private final String printfulReason;
    private final Integer retryAfterSeconds;

    public PrintfulApiException(int httpStatus, Integer printfulCode, String printfulReason) {
        this(httpStatus, printfulCode, printfulReason, null);
    }

    // retryAfterSeconds : lu depuis l'en-tête HTTP Retry-After sur un 429 (PrintfulClient) --
    // null si absent ou si l'erreur n'est pas un 429.
    public PrintfulApiException(int httpStatus, Integer printfulCode, String printfulReason, Integer retryAfterSeconds) {
        super("Erreur API Printful (" + httpStatus + "): " + printfulReason);
        this.httpStatus = httpStatus;
        this.printfulCode = printfulCode;
        this.printfulReason = printfulReason;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public Integer getPrintfulCode() {
        return printfulCode;
    }

    public String getPrintfulReason() {
        return printfulReason;
    }

    public Integer getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
