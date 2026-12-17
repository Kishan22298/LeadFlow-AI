package ai.leadflow.api.lead;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

@Component
public class PhoneNumberNormalizer {

    private static final Pattern ALLOWED_CHARACTERS =
            Pattern.compile("^[+0-9().\\s-]+$");

    private final PhoneNumberUtil phoneNumberUtil;
    private final String defaultRegion;

    public PhoneNumberNormalizer(
            @Value("${leadflow.phone.default-region:IN}")
            String defaultRegion
    ) {
        this.phoneNumberUtil = PhoneNumberUtil.getInstance();
        this.defaultRegion = defaultRegion;
    }

    public String normalizeToE164(String rawPhone) {

        if (rawPhone == null || rawPhone.isBlank()) {
            throw new InvalidPhoneNumberException(
                    "Phone number is required."
            );
        }

        String candidate = rawPhone.trim();

        if (!ALLOWED_CHARACTERS.matcher(candidate).matches()) {
            throw new InvalidPhoneNumberException(
                    "Phone number contains unsupported characters."
            );
        }

        try {
            PhoneNumber parsedNumber =
                    phoneNumberUtil.parse(candidate, defaultRegion);

            if (parsedNumber.hasExtension()) {
                throw new InvalidPhoneNumberException(
                        "Phone extensions are not supported."
                );
            }

            if (!phoneNumberUtil.isPossibleNumber(parsedNumber)
                    || !phoneNumberUtil.isValidNumber(parsedNumber)) {
                throw new InvalidPhoneNumberException(
                        "Phone number is not valid."
                );
            }

            return phoneNumberUtil.format(
                    parsedNumber,
                    PhoneNumberUtil.PhoneNumberFormat.E164
            );

        } catch (NumberParseException exception) {
            throw new InvalidPhoneNumberException(
                    "Unable to parse the supplied phone number.",
                    exception
            );
        }
    }
}