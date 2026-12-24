package app.phueber.seniorlauncher;

/**
 * The Senior Kit apps the Updates screen looks after, in the order they are
 * updated: this app last, because updating it ends the process that does the
 * updating. Pure.
 *
 * The certificate is the SHA-256 of the key every release of that app is
 * signed with, as in its CONTRIBUTING.md. An APK signed with anything else is
 * never installed, wherever it came from.
 */
enum KitApp {
    PHONE("SeniorPhone", "df8c747c8e5e83c547013ee81827b71710e3de66eb416527d6aff42c2aeb2733"),
    ALERT("SeniorAlert", "a8adab92e27f5f9ccd1d1a18e1ddced64eeaf3537d40369598995615d824a928"),
    NAV("SeniorNav", "255e8429f716fd5c8c4d1ffe6731e4d4b13b1a211799fc232e6908f188b2ceb1"),
    LIGHT("SeniorLight", "0a0c7d826f8a45746c7697d65399ea943a61773f8aee9325d867d361a4e4b988"),
    LAUNCHER("SeniorLauncher", "0f1b2ce9a8fb1cfcb4f9d0809fb1d29c4b74551f8ea41bdb0fced0fba8b98a6e");

    /** The product name, the repository's name and the start of the APK's name; the same in every language. */
    final String repo;
    final String pkg;
    final String certificate;

    KitApp(String repo, String certificate) {
        this.repo = repo;
        this.pkg = "app.phueber." + repo.toLowerCase(java.util.Locale.ROOT);
        this.certificate = certificate;
    }

    /** GitHub's newest full release: it leaves out drafts and pre-releases itself. */
    String latestUrl() {
        return "https://api.github.com/repos/SeniorPhoneKit/" + repo + "/releases/latest";
    }
}
