package com.example.instasave

import android.content.Context
import android.content.Intent
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
class InstaSaveScreenTest {
    @get:Rule val hilt = HiltAndroidRule(this)
    @Inject lateinit var downloads: Downloads
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun setup() = hilt.inject()

    @Test fun sharingPrefillsWithoutAutoDownloadingAndSurvivesRecreation() {
        val url = "https://www.instagram.com/reel/Test/"
        val share = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Check this out $url #demo")
        ActivityScenario.launch<MainActivity>(share).use { screen ->
            onView(withId(R.id.link)).check(matches(withText(url)))
            screen.recreate()
            onView(withId(R.id.link)).check(matches(withText(url)))
            assertTrue(downloads.state.value is Transfer.Idle)
            onView(withId(R.id.clear)).perform(scrollTo(), click())
            onView(withId(R.id.link)).check(matches(withText("")))
        }
    }

    @Test fun invalidLinksFailBeforeTheServiceStarts() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { it.findViewById<EditText>(R.id.link).setText("https://example.org/watch") }
            onView(withId(R.id.download)).perform(scrollTo(), click())
            onView(withId(R.id.status)).check(matches(withText(R.string.bad_link)))
            assertEquals(Transfer.Idle, downloads.state.value)
        }
    }

    @Test fun rendersProgressAndAllowsRetryAfterFailure() {
        val link = requireNotNull(VideoLink.parse("https://youtu.be/Example1234"))
        val active = Transfer.Active(link, Quality.BEST)
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { downloads.update(active) }
            onView(withId(R.id.download)).check(matches(withText(R.string.cancel)))
            screen.onActivity {
                downloads.update(active.copy(progress = Progress(Phase.DOWNLOADING, 61)))
            }
            onView(withId(R.id.status)).check(matches(withText(context.getString(R.string.percent, 61))))
            screen.onActivity { downloads.update(active.copy(progress = Progress(Phase.MERGING))) }
            onView(withId(R.id.status)).check(matches(withText(R.string.merging)))
            screen.onActivity { downloads.update(Transfer.Failed(R.string.check_connection)) }
            onView(withId(R.id.download)).check(matches(withText(R.string.download)))
            onView(withId(R.id.status)).check(matches(withText(R.string.check_connection)))
        }
    }

    @Test fun qualityCanBeChangedAndRestored() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            val hd = context.getString(R.string.resolution, 720)
            onView(withId(R.id.qualityRow)).perform(scrollTo(), click())
            onView(withText(hd)).perform(click())
            screen.recreate()
            onView(withId(R.id.quality)).check(matches(withText(hd)))
            onView(withId(R.id.qualityRow)).perform(scrollTo(), click())
            onView(withText(R.string.best)).perform(click())
            onView(withId(R.id.quality)).check(matches(withText(R.string.best)))
        }
    }
}
