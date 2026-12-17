package ai.leadflow.api.lead;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PhoneNumberNormalizerTest {

    private final PhoneNumberNormalizer normalizer =
            new PhoneNumberNormalizer("IN");

    @Test
    void normalizesIndianNationalNumber() {
        String result =
                normalizer.normalizeToE164("98765 43210");

        assertEquals("+919876543210", result);
    }

    @Test
    void acceptsAlreadyInternationalNumber() {
        String result =
                normalizer.normalizeToE164("+91 98765 43210");

        assertEquals("+919876543210", result);
    }

    @Test
    void rejectsTooShortNumber() {
        assertThrows(
                InvalidPhoneNumberException.class,
                () -> normalizer.normalizeToE164("12345")
        );
    }

    @Test
    void rejectsAlphabeticCharactersAndExtensions() {
        assertThrows(
                InvalidPhoneNumberException.class,
                () -> normalizer.normalizeToE164("98765 ABCDE")
        );

        assertThrows(
                InvalidPhoneNumberException.class,
                () -> normalizer.normalizeToE164("9876543210 ext 12")
        );
    }

    @Test
    void rejectsNullAndBlankNumbers() {
        assertThrows(
                InvalidPhoneNumberException.class,
                () -> normalizer.normalizeToE164(null)
        );

        assertThrows(
                InvalidPhoneNumberException.class,
                () -> normalizer.normalizeToE164("   ")
        );
    }
}