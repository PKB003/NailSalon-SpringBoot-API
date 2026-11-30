package com.ttnails.booking_service.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Mã lỗi nghiệp vụ. {@code name()} là {@code errorCode} trả về cho client,
 * {@code httpStatus} là HTTP status tương ứng (S0-02).
 */
@Getter
public enum ErrorCode {
    // 400
    INVALID_DATE("Date must be in the future", HttpStatus.BAD_REQUEST),
    INVALID_TIME("Invalid time format (expected HH:mm)", HttpStatus.BAD_REQUEST),
    INVALID_STATUS("Invalid status value", HttpStatus.BAD_REQUEST),
    INVALID_REQUEST("Invalid request", HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST("Malformed request body", HttpStatus.BAD_REQUEST),
    VALIDATION_FAILED("Validation failed", HttpStatus.BAD_REQUEST),
    WRONG_PASSWORD("Current password is incorrect", HttpStatus.BAD_REQUEST),
    CANCEL_TOO_LATE("Stornierung nur bis 24 Stunden vor dem Termin möglich, bitte anrufen", HttpStatus.BAD_REQUEST),
    APPOINTMENT_PASSED("Termin hat bereits stattgefunden und kann nicht mehr storniert werden", HttpStatus.BAD_REQUEST),
    OUTSIDE_OPENING_HOURS("Termin muss zwischen 09:00 und 18:00 liegen", HttpStatus.BAD_REQUEST),
    INVALID_LOGIN_REQUEST("You must enter at least email or phone", HttpStatus.BAD_REQUEST),
    TOO_MANY_SERVICES("Es können maximal 3 Leistungen pro Termin gebucht werden", HttpStatus.BAD_REQUEST),
    INVALID_SLOT("Der Termin muss auf dem Buchungsraster liegen", HttpStatus.BAD_REQUEST),
    INVALID_TIME_RANGE("Startzeit muss vor der Endzeit liegen", HttpStatus.BAD_REQUEST),
    RESCHEDULE_TOO_LATE("Umbuchung ist nur bis 24 Stunden vor dem Termin möglich, bitte rufen Sie uns an", HttpStatus.BAD_REQUEST),
    REASON_REQUIRED("Für diese Aktion ist eine Begründung erforderlich", HttpStatus.BAD_REQUEST),
    INVALID_CONFIRMATION_CODE("Bestätigungscode ungültig", HttpStatus.BAD_REQUEST),
    INVALID_OTP("Der Code ist ungültig", HttpStatus.BAD_REQUEST),
    OTP_EXPIRED("Der Code ist abgelaufen. Bitte fordern Sie einen neuen an.", HttpStatus.BAD_REQUEST),

    // 400 — Sprint 3 billing
    PAYMENT_SPLIT_MISMATCH("Summe der Zahlungen entspricht nicht dem Rechnungsbetrag", HttpStatus.BAD_REQUEST),
    TIP_DISTRIBUTION_MISMATCH("Summe der Trinkgeldverteilung entspricht nicht dem Trinkgeld", HttpStatus.BAD_REQUEST),
    INVALID_PAYMENT_METHOD("Ungültige Zahlungsart", HttpStatus.BAD_REQUEST),
    INVALID_TAX_CONFIG("Ungültige Steuerkonfiguration", HttpStatus.BAD_REQUEST),
    DEPOSIT_DISABLED("Anzahlungen sind derzeit nicht aktiviert", HttpStatus.BAD_REQUEST),
    REFUND_EXCEEDS_PAYMENT("Erstattungsbetrag übersteigt den Zahlungsbetrag", HttpStatus.BAD_REQUEST),
    INVALID_AMOUNT("Betrag muss größer als 0 sein", HttpStatus.BAD_REQUEST),

    // 400 — Sprint 4 loyalty / voucher / review
    LOYALTY_INSUFFICIENT_POINTS("Nicht genügend Punkte vorhanden", HttpStatus.BAD_REQUEST),
    LOYALTY_REDEEM_BELOW_MIN("Die Mindesteinlösung an Punkten wurde nicht erreicht", HttpStatus.BAD_REQUEST),
    LOYALTY_REDEEM_EXCEEDS_CAP("Der Punkterabatt überschreitet die Obergrenze Ihrer Stufe", HttpStatus.BAD_REQUEST),
    LOYALTY_CUSTOMER_REQUIRED("Für diese Aktion ist ein Kundenkonto erforderlich", HttpStatus.BAD_REQUEST),
    LOYALTY_QR_INVALID("QR-Code ist ungültig", HttpStatus.BAD_REQUEST),
    VOUCHER_MIN_SPEND_NOT_MET("Der Mindestumsatz für diesen Gutschein wurde nicht erreicht", HttpStatus.BAD_REQUEST),
    VOUCHER_VALUE_INVALID("Gutscheinwert ist ungültig", HttpStatus.BAD_REQUEST),
    REFERRAL_SELF("Sie können sich nicht selbst empfehlen", HttpStatus.BAD_REQUEST),
    BIRTHDAY_NOT_ELIGIBLE("Der Geburtstagsbonus ist derzeit nicht verfügbar", HttpStatus.BAD_REQUEST),
    REVIEW_RATING_INVALID("Bewertung muss zwischen 1 und 5 liegen", HttpStatus.BAD_REQUEST),

    // 401 / 403
    FAILED_AUTHENTICATED("Wrong log-in infos", HttpStatus.UNAUTHORIZED),
    AUTHENTICATION_REQUIRED("Authentication required", HttpStatus.UNAUTHORIZED),
    ACCESS_DENIED("You don't have permission", HttpStatus.FORBIDDEN),
    UNAUTHORIZED("You don't have permission", HttpStatus.FORBIDDEN),

    // 404 / 405 / 406 / 409 / 415
    NOT_FOUND("Can't find", HttpStatus.NOT_FOUND),
    LOYALTY_ACCOUNT_NOT_FOUND("Loyalty-Konto nicht gefunden", HttpStatus.NOT_FOUND),
    VOUCHER_NOT_FOUND("Gutschein nicht gefunden", HttpStatus.NOT_FOUND),
    REFERRAL_NOT_FOUND("Empfehlungscode nicht gefunden", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED("HTTP method not allowed", HttpStatus.METHOD_NOT_ALLOWED),
    UNSUPPORTED_MEDIA_TYPE("Unsupported media type", HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    SLOT_FULL("This time slot is full. Please choose another time.", HttpStatus.CONFLICT),
    SLOT_TAKEN("Dieser Zeitraum ist bereits vergeben. Bitte wählen Sie eine andere Zeit.", HttpStatus.CONFLICT),
    NO_STAFF_AVAILABLE("Für die gewählte Zeit ist kein Mitarbeiter verfügbar", HttpStatus.CONFLICT),
    SHIFT_OVERLAP("Die Schicht überschneidet sich mit einer bestehenden Schicht", HttpStatus.CONFLICT),
    TIME_OFF_OVERLAP("Die Abwesenheit überschneidet sich mit einer bestehenden Abwesenheit", HttpStatus.CONFLICT),
    TIME_OFF_CONFLICTS_BOOKING("Die Abwesenheit überschneidet sich mit gebuchten Terminen", HttpStatus.CONFLICT),
    STAFF_USER_ALREADY_LINKED("Dieser Benutzer ist bereits mit einem Mitarbeiter verknüpft", HttpStatus.CONFLICT),
    SERVICE_IN_USE("Die Leistung wird noch von Terminen verwendet und kann nicht gelöscht werden", HttpStatus.CONFLICT),
    USER_EXISTED("User is already existed", HttpStatus.CONFLICT),
    EMAIL_IS_ALREADY_USED("Email already exists", HttpStatus.CONFLICT),
    PHONE_IS_ALREADY_USED("Phone already exists", HttpStatus.CONFLICT),
    BOOKING_ALREADY_CANCELLED("Termin wurde bereits storniert", HttpStatus.CONFLICT),
    BOOKING_ALREADY_COMPLETED("Termin ist bereits abgeschlossen und kann nicht storniert werden", HttpStatus.CONFLICT),
    BOOKING_TERMINAL("Termin ist abgeschlossen oder storniert und kann nicht mehr geändert werden", HttpStatus.CONFLICT),
    INVALID_STATUS_TRANSITION("Statuswechsel ist nicht erlaubt", HttpStatus.CONFLICT),
    COMPLETION_TOO_EARLY("Termin kann erst nach Beginn als abgeschlossen markiert werden", HttpStatus.CONFLICT),
    USER_HAS_BOOKINGS("User hat noch Termine und kann nicht gelöscht werden", HttpStatus.CONFLICT),
    DATA_INTEGRITY_VIOLATION("Datenkonflikt: die Anfrage verletzt bestehende Verknüpfungen", HttpStatus.CONFLICT),
    LATE_CANCEL_BLOCKED("Stornierung innerhalb von 24 Stunden ist nicht möglich. Bitte rufen Sie uns an.", HttpStatus.CONFLICT),
    WAITLIST_DUPLICATE("Sie stehen für diesen Tag bereits auf der Warteliste", HttpStatus.CONFLICT),
    NO_SHOW_BLOCKED("Zu viele nicht wahrgenommene Termine. Bitte kontaktieren Sie uns.", HttpStatus.CONFLICT),
    IDEMPOTENCY_KEY_REUSED("Idempotency-Key wurde bereits mit anderen Daten verwendet", HttpStatus.CONFLICT),
    IDEMPOTENCY_IN_PROGRESS("Anfrage mit diesem Idempotency-Key wird bereits verarbeitet", HttpStatus.CONFLICT),
    OTP_TOO_MANY_ATTEMPTS("Zu viele Versuche. Bitte fordern Sie einen neuen Code an.", HttpStatus.CONFLICT),
    CHECK_IN_TOO_EARLY("Check-in ist erst kurz vor dem Termin möglich", HttpStatus.CONFLICT),
    NO_SHOW_TOO_EARLY("Nicht-Erscheinen kann erst nach dem Terminbeginn markiert werden", HttpStatus.CONFLICT),
    INVOICE_ALREADY_EXISTS("Für diesen Termin wurde bereits eine Rechnung erstellt", HttpStatus.CONFLICT),
    INVOICE_NOT_REFUNDABLE("Für diese Rechnung ist keine Erstattung möglich", HttpStatus.CONFLICT),
    INVOICE_NOT_STORNABLE("Diese Rechnung kann nicht storniert werden", HttpStatus.CONFLICT),
    BOOKING_NOT_PAYABLE("Dieser Termin kann nicht abgerechnet werden", HttpStatus.CONFLICT),
    CASH_SESSION_ALREADY_OPEN("Es ist bereits eine Kassensitzung geöffnet", HttpStatus.CONFLICT),
    CASH_SESSION_NOT_OPEN("Es ist keine Kassensitzung geöffnet", HttpStatus.CONFLICT),
    DEPOSIT_NOT_REFUNDABLE("Diese Anzahlung kann nicht erstattet werden", HttpStatus.CONFLICT),

    // 409 — Sprint 4 loyalty / voucher / review
    LOYALTY_QR_EXPIRED("QR-Code ist abgelaufen. Bitte neu erzeugen.", HttpStatus.CONFLICT),
    LOYALTY_QR_ALREADY_USED("QR-Code wurde bereits verwendet", HttpStatus.CONFLICT),
    LOYALTY_BOOKING_NOT_INVOICED("Für diesen Termin wurde noch keine Rechnung erstellt", HttpStatus.CONFLICT),
    LOYALTY_BOOKING_CUSTOMER_MISMATCH("QR-Code gehört nicht zu diesem Termin", HttpStatus.CONFLICT),
    VOUCHER_EXPIRED("Gutschein ist abgelaufen", HttpStatus.CONFLICT),
    VOUCHER_NOT_STARTED("Gutschein ist noch nicht gültig", HttpStatus.CONFLICT),
    VOUCHER_INACTIVE("Gutschein ist nicht aktiv", HttpStatus.CONFLICT),
    VOUCHER_USAGE_LIMIT_REACHED("Gutschein wurde bereits vollständig eingelöst", HttpStatus.CONFLICT),
    VOUCHER_CUSTOMER_LIMIT_REACHED("Gutschein wurde von Ihnen bereits eingelöst", HttpStatus.CONFLICT),
    VOUCHER_NOT_STACKABLE("Dieser Gutschein kann nicht mit anderen Rabatten kombiniert werden", HttpStatus.CONFLICT),
    VOUCHER_ALREADY_REDEEMED("Gutschein wurde für diesen Termin bereits verwendet", HttpStatus.CONFLICT),
    REVIEW_BOOKING_NOT_COMPLETED("Nur abgeschlossene Termine können bewertet werden", HttpStatus.CONFLICT),
    REVIEW_ALREADY_EXISTS("Für diesen Termin existiert bereits eine Bewertung", HttpStatus.CONFLICT),
    REVIEW_NOT_MODERATABLE("Bewertung kann in diesem Status nicht bearbeitet werden", HttpStatus.CONFLICT),
    REFERRAL_ALREADY_REDEEMED("Sie wurden bereits empfohlen", HttpStatus.CONFLICT),
    REFERRAL_CODE_ALREADY_BOUND("Dieser Empfehlungscode wurde bereits verwendet", HttpStatus.CONFLICT),
    BENEFIT_NOT_AVAILABLE("Diese Vorteilsleistung ist derzeit nicht verfügbar", HttpStatus.CONFLICT),

    // 429
    TOO_MANY_REQUESTS("Zu viele Anfragen. Bitte versuchen Sie es später erneut.", HttpStatus.TOO_MANY_REQUESTS),

    // 500
    ERROR_IN_GENERATING_TOKEN("Error generating token", HttpStatus.INTERNAL_SERVER_ERROR),
    INTERNAL_ERROR("Internal server error", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String message;
    private final HttpStatus httpStatus;

    ErrorCode(String message, HttpStatus httpStatus) {
        this.message = message;
        this.httpStatus = httpStatus;
    }
}
