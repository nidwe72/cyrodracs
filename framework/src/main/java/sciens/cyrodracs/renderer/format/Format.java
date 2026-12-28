package sciens.cyrodracs.renderer.format;

/**
 * The formats of a value (renderables.md RN2.7), used by Field, Range and Text
 * placeholders ({@code {price:money}}). The constants carry the names the
 * configuration and the Text placeholders use, so they are written in camel
 * case ({@code asIs}, {@code dateTime}), not in capitals.
 *
 * <p>Which options a format reads (on {@code FormattedPiece}):
 * <ul>
 *   <li>{@link #asIs}: none; the text the old Java engine produces for the value;</li>
 *   <li>{@link #number}: pattern (optional);</li>
 *   <li>{@link #decimal}: digits, pattern (optional);</li>
 *   <li>{@link #money}: currency, or a path to a currency (else the app's default currency);</li>
 *   <li>{@link #year}: none;</li>
 *   <li>{@link #date}: style, pattern (optional);</li>
 *   <li>{@link #time}: seconds, pattern (optional);</li>
 *   <li>{@link #dateTime}: style, pattern (optional);</li>
 *   <li>{@link #enumText}: none;</li>
 *   <li>{@link #yesNo}: the word pair, or the check mark.</li>
 * </ul>
 * A pattern (Java pattern letters) wins over the style.
 */
public enum Format {
    asIs, number, decimal, money, year, date, time, dateTime, enumText, yesNo;

    /** The formats that take a number pattern ({@code #,##0.00}, {@link java.text.DecimalFormat}). */
    public boolean takesNumberPattern() {
        return this == number || this == decimal || this == money;
    }

    /** The formats that take a date and time pattern ({@code EEE d. MMM}, {@link java.time.format.DateTimeFormatter}). */
    public boolean takesDateTimePattern() {
        return this == date || this == time || this == dateTime;
    }
}
