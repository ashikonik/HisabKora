package com.hisabkora.app.domain.sms

import org.junit.Assert.assertEquals
import org.junit.Test

class SenderFilterTest {

    @Test
    fun `rejects personal Bangladeshi phone numbers`() {
        assertEquals(
            SenderClassification.IGNORE_PERSONAL,
            SenderFilter.classify("01711223344", "You have received Tk 500 from me"),
        )
        assertEquals(
            SenderClassification.IGNORE_PERSONAL,
            SenderFilter.classify("+8801812345678", "Payment of Tk 200 to shop"),
        )
    }

    @Test
    fun `rejects OTP and verification messages even from known senders`() {
        assertEquals(
            SenderClassification.IGNORE_OTP,
            SenderFilter.classify("bKash", "Your bKash verification code is 492011. Do not share OTP with anyone."),
        )
        assertEquals(
            SenderClassification.IGNORE_OTP,
            SenderFilter.classify("CITYBANK", "OTP 883120 for Tk 1,500.00 transaction. Never share PIN."),
        )
    }

    @Test
    fun `rejects promotional messages without settled transaction markers`() {
        assertEquals(
            SenderClassification.IGNORE_PROMO,
            SenderFilter.classify("Nagad", "Get up to Tk 200 cashback offer on 20% discount campaign valid till Friday!"),
        )
        assertEquals(
            SenderClassification.IGNORE_NON_FINANCIAL,
            SenderFilter.classify("EBL", "Your transaction of Tk 3,200.00 at AARONG was declined due to insufficient balance."),
        )
    }

    @Test
    fun `accepts genuine financial MFS, bank, utility, and unknown TrxID messages`() {
        assertEquals(
            SenderClassification.ACCEPT_KNOWN_FINANCIAL,
            SenderFilter.classify("bKash", "Payment of Tk 450.00 to Shwapno is successful. Fee Tk 0.00. TrxID 9AB12CD34E"),
        )
        assertEquals(
            SenderClassification.ACCEPT_KNOWN_FINANCIAL,
            SenderFilter.classify("DESCO", "Your DESCO bill of Tk 1,450.00 is paid. TrxID D998877"),
        )
        assertEquals(
            SenderClassification.ACCEPT_FINANCIAL_CANDIDATE,
            SenderFilter.classify("NEWMFS", "Paid Tk 300.00 to ABC. TrxID XYZ98765."),
        )
    }
}
