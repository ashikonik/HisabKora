package com.hisabkora.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTextExactly
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hisabkora.app.presentation.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * The end-to-end path, driven through the real UI.
 *
 * What this proves, and what it does not:
 *
 *   - It proves the *device* can register, save a transaction, and that
 *     the save reaches the backend — because the script that runs this
 *     test then asserts the row exists in Postgres.
 *   - It does **not** prove the OCR camera path, which needs a real
 *     camera (`OcrRecognitionTest` covers the recognition half; the
 *     capture half is in `docs/real-device-testing.md`).
 *
 * The authoritative check is the Postgres assertion in
 * `scripts/e2e-emulator.sh`, because only the database can say whether
 * the row really landed. The assertions here are about the UI doing what
 * it should.
 *
 * `adb shell input tap X Y` is coordinate-fragile and layout-dependent;
 * Compose UI testing addresses nodes by semantics, which is why this is
 * an instrumented test rather than a shell script.
 *
 * Text fields are matched with [hasSetTextAction] rather than by their
 * label: in Compose the label of an `OutlinedTextField` is a *separate*
 * node from the editable one, so `onNodeWithText("Amount")` finds the
 * caption, not the field you type into.
 */
@RunWith(AndroidJUnit4::class)
class E2ESyncTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun aUserCanRegisterSaveATransactionAndSeeItOnTheDashboard() {
        // A fresh address per run, so the test is re-runnable against a
        // database that already holds earlier runs.
        val email = "e2e-${UUID.randomUUID()}@hisabkora.test"
        val password = "supersecret123"
        val merchant = "E2E Merchant"

        // ── register ──────────────────────────────────────────────────
        composeRule.onNodeWithText("Sign in").performClick()
        composeRule.onNodeWithText("Need an account? Register").performClick()

        typeIntoFirstField(email)
        typeIntoSecondField(password)

        composeRule.onNodeWithText("Create account").performClick()

        // The account button now shows the signed-in user's address,
        // which proves the token was stored and the auth state flipped.
        composeRule.waitUntil(timeoutMillis = 30_000) {
            composeRule.onAllNodes(hasTextExactly(email)).fetchSemanticsNodes().isNotEmpty()
        }

        // ── save a transaction ─────────────────────────────────────────
        composeRule.onNodeWithContentDescription("Add transaction").performClick()

        // The entry form has two text fields in order: amount, then
        // merchant. Matching them by position within the form is
        // robust here because the form's field order is fixed.
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("125.50")
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput(merchant)

        composeRule.onNodeWithText("Save").performClick()

        // Back on the dashboard, the new row is in the local ledger.
        composeRule.waitUntil(timeoutMillis = 30_000) {
            composeRule.onAllNodes(hasTextExactly(merchant)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(merchant).assertIsDisplayed()
    }

    private fun typeIntoFirstField(text: String) {
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput(text)
    }

    private fun typeIntoSecondField(text: String) {
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput(text)
    }
}
