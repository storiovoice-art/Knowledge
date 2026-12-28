package de.wissensatlas.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Durchläuft die wichtigsten Seiten in mehreren Anzeigeformen und legt Bilder unter build/bildschirmfotos ab. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [35])
class ScreenshotTest(private val form: String, qualifiers: String, fontScale: Float) {
    init {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) = rule.waitUntil(8_000) {
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val file = File("build/bildschirmfotos/$form-$name.png").apply { parentFile!!.mkdirs() }
        val bitmap = rule.runOnUiThread {
            val view = rule.activity.window.decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun list() = rule.onAllNodes(hasScrollAction()).onFirst()
    private fun tab(label: String) = rule.onAllNodesWithText(label).onLast().performClick()
    private fun open(text: String) {
        list().performScrollToNode(hasText(text, substring = true))
        rule.onAllNodesWithText(text, substring = true).onFirst().performClick()
    }

    @Test fun seiten() {
        waitFor("Entdecken")
        shot("01-entdecken")
        tab("Themen")
        waitFor("Geschichte")
        shot("02-themen")
        open("Geschichte")
        shot("03-geschichte")
        tab("Suche")
        rule.onNodeWithContentDescription("Suchbegriff").performTextInput("Rom")
        waitFor("4 Artikel")
        shot("04-suche")
        open("Warum gab Rom nach Cannae nicht auf?")
        waitFor("Min. Lesezeit")
        shot("05-artikel-oben")
        list().performScrollToNode(hasText("Herkunft", substring = true))
        shot("06-artikel-unten")
        rule.onNodeWithContentDescription("Zurück").performClick()
        tab("Bibliothek")
        shot("07-bibliothek")
        tab("Entdecken")
        rule.onNodeWithContentDescription("Einstellungen").performClick()
        shot("08-einstellungen")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun formen() = listOf(
            arrayOf<Any>("hell", "w360dp-h740dp-notnight-xhdpi", 1f),
            arrayOf<Any>("dunkel", "w360dp-h740dp-night-xhdpi", 1f),
            arrayOf<Any>("gross", "w360dp-h740dp-notnight-xhdpi", 2f),
            arrayOf<Any>("tablet", "w1000dp-h700dp-notnight-xhdpi", 1f),
        )
    }
}
