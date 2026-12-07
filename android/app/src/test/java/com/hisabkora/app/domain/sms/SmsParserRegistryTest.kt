package com.hisabkora.app.domain.sms

import com.hisabkora.app.domain.model.AccountTag
import com.hisabkora.app.domain.model.TransactionCategory
import com.hisabkora.app.domain.model.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZonedDateTime

class SmsParserRegistryTest {

    private val fallbackNow: Instant = Instant.parse("2026-02-15T10:00:00Z")

    @Test
    fun `parses bKash received, cash in, payment, send money, cash out, and recharge`() {
        val recv = SmsParserRegistry.parse(
            "bKash",
            "You have received Tk 1,500.00 from 01711223344. Ref lunch. Fee Tk 0.00. Balance Tk 3,250.00. TrxID 9AB12CD34E at 15/02/2026 14:22",
            fallbackNow,
        )
        assertNotNull(recv)
        assertEquals(TransactionKind.INCOME, recv!!.kind)
        assertEquals(150_000L, recv.amountMinor)
        assertEquals(0L, recv.feeMinor)
        assertEquals(325_000L, recv.reportedBalanceMinor)
        assertEquals("01711223344", recv.merchant)
        assertEquals("9AB12CD34E", recv.txnId)
        assertEquals(AccountTag.BKASH, recv.accountTag)
        assertEquals(TransactionCategory.RECEIVED_MONEY, recv.suggestedCategory)
        val expectedInstant = ZonedDateTime.of(2026, 2, 15, 14, 22, 0, 0, SmsAmountParser.DHAKA_ZONE).toInstant()
        assertEquals(expectedInstant, recv.occurredAt)

        val pay = SmsParserRegistry.parse(
            "bKash",
            "Payment of Tk 450.00 to Shwapno is successful. Fee Tk 0.00. Balance Tk 2,800.00. TrxID 9AB12PAY99",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, pay.kind)
        assertEquals(45_000L, pay.amountMinor)
        assertEquals("Shwapno", pay.merchant)
        assertEquals("9AB12PAY99", pay.txnId)

        val send = SmsParserRegistry.parse(
            "bKash",
            "Send Money Tk 500.00 to 01911223344 successful. Fee Tk 5.00. Balance Tk 2,295.00. TrxID 9AB12SND11",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, send.kind)
        assertEquals(50_000L, send.amountMinor)
        assertEquals(500L, send.feeMinor)
        assertEquals("01911223344", send.merchant)

        val cashOut = SmsParserRegistry.parse(
            "bKash",
            "Cash Out Tk 1,000.00 to 01811223344 successful. Fee Tk 18.50. Balance Tk 1,276.50. TrxID 9AB12CO22",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, cashOut.kind)
        assertEquals(100_000L, cashOut.amountMinor)
        assertEquals(1_850L, cashOut.feeMinor)
    }

    @Test
    fun `parses Nagad cash in, payment, and utility bill pay`() {
        val cashIn = SmsParserRegistry.parse(
            "Nagad",
            "Cash In Received. Amount: Tk 2,000.00 Sender: 01755667788 TrxID: 72KLM98P Balance: Tk 4,500.00",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.INCOME, cashIn.kind)
        assertEquals(200_000L, cashIn.amountMinor)
        assertEquals(AccountTag.NAGAD, cashIn.accountTag)
        assertEquals("72KLM98P", cashIn.txnId)

        val pay = SmsParserRegistry.parse(
            "NAGAD",
            "Payment Successful. Amount: Tk 320.50 To: Aarong Fee: Tk 0.00 TrxID: 73PAY112 Balance: Tk 4,179.50",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, pay.kind)
        assertEquals(32_050L, pay.amountMinor)
        assertEquals("Aarong", pay.merchant)

        val bill = SmsParserRegistry.parse(
            "Nagad",
            "Bill Pay Successful. Amount: Tk 1,200.00 Biller: DESCO TrxID: 74DESCO1 Balance: Tk 2,979.50",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, bill.kind)
        assertEquals("DESCO", bill.merchant)
        assertEquals(TransactionCategory.UTILITIES, bill.suggestedCategory)
    }

    @Test
    fun `parses Rocket and Upay SMS`() {
        val rocket = SmsParserRegistry.parse(
            "ROCKET",
            "Tk500.00 debited from A/C:**123 for Payment to Unimart TrxId: R987654. Avl Bal: Tk1500.00",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, rocket.kind)
        assertEquals(50_000L, rocket.amountMinor)
        assertEquals(AccountTag.ROCKET, rocket.accountTag)
        assertEquals("Unimart", rocket.merchant)
        assertEquals("R987654", rocket.txnId)

        val upay = SmsParserRegistry.parse(
            "UPAY",
            "You have received Tk 750.00 from 01611223344. TrxID U12345. Balance Tk 1,250.00",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.INCOME, upay.kind)
        assertEquals(75_000L, upay.amountMinor)
        assertEquals(AccountTag.UPAY, upay.accountTag)
        assertEquals("U12345", upay.txnId)
    }

    @Test
    fun `parses Bangladeshi bank card POS, ATM, salary credit, utilities, and telco`() {
        val cardSpend = SmsParserRegistry.parse(
            "CITYBANK",
            "BDT 1,250.00 spent on Card ****1234 at PATHAO FOOD on 15/02/2026 19:10. Avl Bal: BDT 14,500.00",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, cardSpend.kind)
        assertEquals(125_000L, cardSpend.amountMinor)
        assertEquals(AccountTag.BANK, cardSpend.accountTag)
        assertEquals("PATHAO FOOD", cardSpend.merchant)

        val salary = SmsParserRegistry.parse(
            "BRACBANK",
            "Your A/C ****9876 has been credited with BDT 65,000.00 for Monthly Salary. Avl Bal: BDT 82,000.00",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.INCOME, salary.kind)
        assertEquals(6_500_000L, salary.amountMinor)
        assertEquals(TransactionCategory.SALARY, salary.suggestedCategory)

        val gp = SmsParserRegistry.parse(
            "GRAMEENPHONE",
            "Tk 100.00 recharge successful on 01711223344. TrxID GP998877",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, gp.kind)
        assertEquals(10_000L, gp.amountMinor)
        assertEquals(TransactionCategory.MOBILE_RECHARGE, gp.suggestedCategory)

        val unknownUnparsed = SmsParserRegistry.parse(
            "UNKNOWN",
            "Reference update without transaction format.",
            fallbackNow,
        )
        assertNull(unknownUnparsed)

        // Bank A/C debit mentioning bKash must remain BANK rather than being hijacked by BkashSmsParser
        val bankToBkash = SmsParserRegistry.parse(
            "BRACBANK",
            "Your A/C ****1122 debited Tk 500.00 for transfer to bKash. Avl Bal: Tk 12,000.00",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, bankToBkash.kind)
        assertEquals(AccountTag.BANK, bankToBkash.accountTag)

        // Nagad payment alert containing "received" word must classify as EXPENSE
        val nagadMerchantReceived = SmsParserRegistry.parse(
            "NAGAD",
            "Payment of Tk 300.00 to Store received successfully. Balance: Tk 1,700.00",
            fallbackNow,
        )!!
        assertEquals(TransactionKind.EXPENSE, nagadMerchantReceived.kind)
    }
}
