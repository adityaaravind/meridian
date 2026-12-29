package com.noop.ui

import com.noop.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.ui.graphics.vector.ImageVector

// MARK: - AppChangelog
//
// Meridian's own release notes, for the "What's New" sheet and the Updates inbox. Meridian is a new app
// built on NOOP: NOOP's releases stay in NOOP's changelog and never appear here.
//
// Icon mapping (SF Symbol → Material, all verified to resolve in material-icons-extended):
//   flask           → Icons.Outlined.Science        (independent / experimental)
//   checkmark.seal  → Icons.Outlined.VerifiedUser   (the supported path)
//   hourglass       → Icons.Outlined.HourglassEmpty (scores build over time)
//   lock.shield     → Icons.Outlined.Shield         (everything stays on-device)

object AppChangelog {

    /** The newest release below. A test keeps it equal to `versionName`, so no version ships without its notes. */
    const val CURRENT_VERSION = "1.0.7"

    data class Release(
        val version: String,
        val title: String,
        val date: String,
        val items: List<String>,
    )

    /** Newest first. Built on each read, so a change of language applies at once. */
    val releases: List<Release>
        get() = listOf(
            Release(
                version = CURRENT_VERSION,
                title = uiString(R.string.cl_107_title),
                date = uiString(R.string.cl_100_date),
                items = listOf(uiString(R.string.cl_107_night), uiString(R.string.cl_107_evening), uiString(R.string.cl_107_again), uiString(R.string.cl_107_bed)),
            ),
            Release(
                version = "1.0.6",
                title = uiString(R.string.cl_106_title),
                date = uiString(R.string.cl_100_date),
                items = listOf(uiString(R.string.cl_106_crash), uiString(R.string.cl_106_history), uiString(R.string.cl_106_live)),
            ),
            Release(
                version = "1.0.5",
                title = uiString(R.string.cl_105_title),
                date = uiString(R.string.cl_100_date),
                items = listOf(uiString(R.string.cl_105_end), uiString(R.string.cl_105_stop), uiString(R.string.cl_105_all), uiString(R.string.cl_105_beats)),
            ),
            Release(
                version = "1.0.4",
                title = uiString(R.string.cl_104_title),
                date = uiString(R.string.cl_100_date),
                items = listOf(uiString(R.string.cl_104_day), uiString(R.string.cl_104_buzz), uiString(R.string.cl_104_goals), uiString(R.string.cl_104_settings)),
            ),
            Release(
                version = "1.0.3",
                title = uiString(R.string.cl_103_title),
                date = uiString(R.string.cl_100_date),
                items = listOf(uiString(R.string.cl_103_import), uiString(R.string.cl_103_buzz), uiString(R.string.cl_103_words), uiString(R.string.cl_103_fit), uiString(R.string.cl_103_update)),
            ),
            Release(
                version = "1.0.2",
                title = uiString(R.string.cl_102_title),
                date = uiString(R.string.cl_100_date),
                items = listOf(uiString(R.string.cl_102_tell), uiString(R.string.cl_102_story), uiString(R.string.cl_102_notes)),
            ),
            Release(
                version = "1.0.1",
                title = uiString(R.string.cl_101_title),
                date = uiString(R.string.cl_100_date),
                items = listOf(uiString(R.string.cl_101_name), uiString(R.string.cl_101_move)),
            ),
            Release(
                version = "1.0",
                title = uiString(R.string.cl_100_title),
                date = uiString(R.string.cl_100_date),
                items = listOf(
                    uiString(R.string.cl_100_link),
                    uiString(R.string.cl_100_beats),
                    uiString(R.string.cl_100_honest),
                    uiString(R.string.cl_100_touch),
                    uiString(R.string.cl_100_move),
                    uiString(R.string.cl_100_pages),
                ),
            ),
            Release(
                version = "1.0-beta",
                title = uiString(R.string.cl_beta_title),
                date = uiString(R.string.cl_100_date),
                items = listOf(uiString(R.string.cl_beta_first), uiString(R.string.cl_beta_noop)),
            ),
        )

    data class Expectation(
        val icon: ImageVector,
        val title: String,
        val body: String,
    )

    val expectations: List<Expectation> = listOf(
        Expectation(
            icon = Icons.Outlined.Science,
            title = uiString(R.string.l10n_app_changelog_independent_and_experimental_f9b65317),
            body = uiString(R.string.onboarding_expectation_independent_body),
        ),
        Expectation(
            icon = Icons.Outlined.VerifiedUser,
            title = uiString(R.string.l10n_app_changelog_whoop_4_0_is_the_supported_16893d9d),
            body = uiString(R.string.onboarding_expectation_whoop_support_body),
        ),
        Expectation(
            icon = Icons.Outlined.HourglassEmpty,
            title = uiString(R.string.l10n_app_changelog_your_scores_build_over_a_few_41388c54),
            body = uiString(R.string.onboarding_expectation_scores_body),
        ),
        Expectation(
            icon = Icons.Outlined.Shield,
            title = uiString(R.string.l10n_app_changelog_everything_stays_on_your_device_575125e9),
            body = uiString(R.string.onboarding_expectation_local_body),
        ),
    )
}
