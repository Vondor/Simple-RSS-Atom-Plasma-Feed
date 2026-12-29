# Dependencies of the Android app

Only free licences, free for commercial use, no fees. Versions checked on 2026-12-29; the owner approves this list by merging it. The first build confirms each licence from the package itself.

| Name | Version | Licence | In the app? | Why |
|---|---|---|---|---|
| Kotlin, with its Compose and serialization plugins | 2.4.21 | Apache-2.0 | yes | language |
| Compose BOM: ui, foundation, material3 | 2026.12.00 | Apache-2.0 | yes | app screens |
| androidx.activity:activity-compose | 1.13.1 | Apache-2.0 | yes | connects Android and Compose |
| androidx.glance:glance-appwidget | 1.2.0 | Apache-2.0 | yes | home screen widget |
| androidx.work:work-runtime | 2.12.0 | Apache-2.0 | yes | refresh in the background |
| androidx.datastore:datastore | 1.3.0 | Apache-2.0 | yes | settings and last articles |
| kotlinx-serialization-json | 1.12.0 | Apache-2.0 | yes | file format of the stored data |
| kotlinx-coroutines | 1.11.0 | Apache-2.0 | yes | loading feeds side by side |
| Android Gradle Plugin | 9.5.3 | Apache-2.0 | no, build only | build |
| Gradle | 9.6.0 | Apache-2.0 | no, build only | build |
| JUnit 4 | 4.13.2 | EPL-1.0 | no, tests only | tests |
| androidx.test runner, ext-junit, uiautomator; Compose ui-test | 1.7.0, 1.3.0, 2.4.1, BOM | Apache-2.0 | no, tests only | tests on a phone or emulator |
| ktlint | pinned with the first build | MIT | no, CI only | code format |

From this repository's Plasma widget (GPL-3.0-or-later, same owner): the feed rules and their test cases, the translations and the icon.
