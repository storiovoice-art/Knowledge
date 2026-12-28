package de.wissensatlas.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Bedienwege ohne Netz, auf einem schmalen Gerät mit 360 dp Breite. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi")
class AppFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) = rule.waitUntil(15_000) {
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun tab(label: String) = rule.onNodeWithText(label).performClick()
    private fun list() = rule.onAllNodes(hasScrollAction()).onFirst()

    private fun open(text: String) {
        list().performScrollToNode(hasText(text, substring = true))
        rule.onAllNodesWithText(text, substring = true).onFirst().performClick()
    }

    @Test fun `Hannibal über den Themenbaum, Beleg und zurück`() {
        waitFor("Entdecken")
        tab("Themen")
        open("Geschichte")
        open("Antike")
        open("Persönlichkeiten")
        waitFor("2 Beiträge")
        open("Was machte Hannibal für Rom so gefährlich?")
        waitFor("Der karthagische Feldherr")
        list().performScrollToNode(hasContentDescription("Beleg: Uni Hamburg"))
        rule.onAllNodes(hasContentDescription("Beleg: Uni Hamburg")).onFirst().performClick()
        waitFor("Die Folgen der Schlacht von Cannae")
        rule.onNodeWithText("Originalseite öffnen").assertIsDisplayed()
    }

    @Test fun `Vertrauensfrage führt zum Vergleich`() {
        waitFor("Entdecken")
        tab("Suche")
        rule.onNodeWithContentDescription("Suchbegriff").performTextInput("Vertrauensfrage")
        waitFor("Vergleich: Vertrauensfrage und Misstrauensvotum")
        open("Vergleich: Vertrauensfrage")
        waitFor("Wer stellt den Antrag?")
        list().performScrollToNode(hasText("Was ist die Rechtsfolge?"))
        rule.onNodeWithText("Was ist die Rechtsfolge?").assertIsDisplayed()
    }

    @Test fun `Zurück führt an die exakte Lesestelle`() {
        waitFor("Entdecken")
        tab("Suche")
        rule.onNodeWithContentDescription("Suchbegriff").performTextInput("Zweiter Punischer Krieg")
        waitFor("Warum endete ein Krieg")
        open("Warum endete ein Krieg")
        waitFor("Vier Daten")
        list().performScrollToNode(hasText("Herkunft", substring = true))
        list().performScrollToNode(hasText("Die größte Niederlage Roms", substring = true))
        val before = rule.onNodeWithText("Die größte Niederlage Roms", substring = true).fetchSemanticsNode().boundsInRoot
        rule.onNodeWithText("Die größte Niederlage Roms", substring = true).performClick()
        waitFor("Warum gab Rom nach Cannae nicht auf?")
        rule.onNodeWithContentDescription("Zurück").performClick()
        waitFor("Die größte Niederlage Roms")
        val after = rule.onNodeWithText("Die größte Niederlage Roms", substring = true).fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(before, after)
    }

    @Test fun `Tippfehler, leere Treffer und Online-Hinweis ohne Netz`() {
        waitFor("Entdecken")
        tab("Suche")
        rule.onNodeWithContentDescription("Suchbegriff").performTextInput("Hanibal")
        waitFor("Gezeigt wird „Hannibal“")
        open("Trotzdem nach „Hanibal“ suchen")
        waitFor("Keine Treffer in den eigenen Artikeln")
        rule.onNodeWithText("Eigene Artikel").assertIsDisplayed()
        rule.onAllNodesWithText("Online nachschlagen").onFirst().performClick()
        waitFor("noch nicht eingerichtet")
    }
}
