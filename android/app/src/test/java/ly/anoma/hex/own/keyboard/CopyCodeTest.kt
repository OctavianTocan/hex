package ly.anoma.hex.own

import org.junit.Assert.assertEquals
import org.junit.Test

class CopyCodeTest {
    @Test fun contextualNumberWinsOverAnUnrelatedReceipt() {
        assertEquals(listOf("654321"),CopyCode.candidates("Invoice 20271234 was issued in April. Verification code: 654321.",emptyList()))
        assertEquals(listOf("098765"),CopyCode.candidates("El código de verificación es 098765.",emptyList()))
        assertEquals(listOf("1234"),CopyCode.candidates("OTP\n1234",emptyList()))
        assertEquals(listOf("123456"),CopyCode.candidates("123456 is your verification code",emptyList()))
        assertEquals(emptyList<String>(),CopyCode.candidates("Invoice 63724. No numeric passcode is written here. " + "x".repeat(60) + " 123456", listOf(8..12)))
    }
    @Test fun excludedUrlMailPhoneOrDistantNumberDoesNotBecomeACode() {
        val url="https://example.test/verification/123456"
        assertEquals(emptyList<String>(),CopyCode.candidates(url,listOf(url.indices)))
        val phone="Code expires soon. Call +34 6000 12345"
        val from=phone.indexOf('+')
        assertEquals(emptyList<String>(),CopyCode.candidates(phone,listOf(from until phone.length)))
        assertEquals(emptyList<String>(),CopyCode.candidates("Order number 123456",emptyList()))
        assertEquals(emptyList<String>(),CopyCode.candidates("Verification code\n\n123456",emptyList()))
        assertEquals(emptyList<String>(),CopyCode.candidates("Code " + "x".repeat(70) + " 123456",emptyList()))
    }
}
