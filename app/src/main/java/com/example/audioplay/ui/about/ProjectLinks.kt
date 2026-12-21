package com.example.audioplay.ui.about

/**
 * Every outside link the app shows, in one place. null = not set up yet: the
 * row still shows, greyed out, so the page is complete; filling in an address
 * here turns it on everywhere.
 */
object ProjectLinks {
    // The project
    val GITHUB_REPO: String? = "https://github.com/odetunes/android"
    val GITHUB_ISSUES: String? = "https://github.com/odetunes/android/issues"
    val PLAY_STORE: String? = null

    // The developer
    val DEVELOPER_GITHUB: String? = "https://github.com/jkrishna31"

    /** About → Acknowledgements: the README's section of thanks. */
    const val ACKNOWLEDGEMENTS = "https://github.com/odetunes/android#acknowledgements"

    /** About → User guide: the website's guide to every feature. */
    const val USER_GUIDE = "https://odetunes.github.io/guide/"

    /** About → Privacy policy: the website's page, also linked from the Play listing. */
    const val PRIVACY_POLICY = "https://odetunes.github.io/privacy/"

    // Donations
    val BUY_ME_A_COFFEE: String? = "https://buymeacoffee.com/jkrishna31"
    val KO_FI: String? = null
    val PAYPAL: String? = null
    val PATREON: String? = "https://www.patreon.com/jkrishna31"
    val LIBERAPAY: String? = "https://liberapay.com/jkrishna31"
    val GITHUB_SPONSORS: String? = "https://github.com/sponsors/jkrishna31"
}
