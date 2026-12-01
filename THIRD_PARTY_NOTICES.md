# Third-party notices

Escale's source is distributed under the [GNU GPL v3.0 or later](LICENSE). Third-party components retain their own licenses.

## Android libraries

The entries below come from the resolved release dependency graph for this version. They include Maven BOMs, multiplatform modules, Android and JVM variants, and transitive libraries. Every entry in this table declares Apache License 2.0 in its published Maven POM or its parent POM. The Apache license is included with the app. [License text](third_party/apache-2.0/LICENSE.txt)

| Maven group | Artifacts | Resolved version |
| --- | --- | --- |
| `androidx.activity` | `activity`, `activity-compose`, `activity-ktx` | 1.12.4 |
| `androidx.annotation` | `annotation`, `annotation-jvm` | 1.10.0 |
| `androidx.annotation` | `annotation-experimental` | 1.4.1 |
| `androidx.appcompat` | `appcompat`, `appcompat-resources` | 1.2.0 |
| `androidx.arch.core` | `core-common`, `core-runtime` | 2.2.0 |
| `androidx.autofill` | `autofill` | 1.0.0 |
| `androidx.biometric` | `biometric` | 1.1.0 |
| `androidx.browser` | `browser` | 1.9.0 |
| `androidx.collection` | `collection`, `collection-jvm`, `collection-ktx` | 1.6.0 |
| `androidx.compose` | `compose-bom` | 2026.11.01 |
| `androidx.compose.animation` | `animation`, `animation-android`, `animation-core`, `animation-core-android` | 1.13.0 |
| `androidx.compose.foundation` | `foundation`, `foundation-android`, `foundation-layout`, `foundation-layout-android` | 1.13.0 |
| `androidx.compose.material` | `material-ripple`, `material-ripple-android` | 1.13.0 |
| `androidx.compose.material3` | `material3`, `material3-android`, `material3-ripple`, `material3-ripple-android` | 1.5.0 |
| `androidx.compose.runtime` | `runtime`, `runtime-android`, `runtime-annotation`, `runtime-annotation-android`, `runtime-retain`, `runtime-retain-android`, `runtime-saveable`, `runtime-saveable-android` | 1.13.0 |
| `androidx.compose.ui` | `ui`, `ui-android`, `ui-geometry`, `ui-geometry-android`, `ui-graphics`, `ui-graphics-android`, `ui-text`, `ui-text-android`, `ui-tooling-preview`, `ui-tooling-preview-android`, `ui-unit`, `ui-unit-android`, `ui-util`, `ui-util-android` | 1.13.0 |
| `androidx.concurrent` | `concurrent-futures` | 1.1.0 |
| `androidx.core` | `core-viewtree` | 1.0.0 |
| `androidx.core` | `core`, `core-ktx` | 1.19.0 |
| `androidx.cursoradapter` | `cursoradapter` | 1.0.0 |
| `androidx.customview` | `customview`, `customview-poolingcontainer` | 1.0.0 |
| `androidx.drawerlayout` | `drawerlayout` | 1.0.0 |
| `androidx.emoji2` | `emoji2` | 1.7.0 |
| `androidx.fragment` | `fragment` | 1.3.6 |
| `androidx.graphics` | `graphics-shapes`, `graphics-shapes-android` | 1.0.1 |
| `androidx.graphics` | `graphics-path` | 1.1.0 |
| `androidx.interpolator` | `interpolator` | 1.0.0 |
| `androidx.lifecycle` | `lifecycle-common`, `lifecycle-common-java8`, `lifecycle-common-jvm`, `lifecycle-livedata`, `lifecycle-livedata-core`, `lifecycle-livedata-core-ktx`, `lifecycle-process`, `lifecycle-runtime`, `lifecycle-runtime-android`, `lifecycle-runtime-compose`, `lifecycle-runtime-compose-android`, `lifecycle-runtime-ktx`, `lifecycle-runtime-ktx-android`, `lifecycle-viewmodel`, `lifecycle-viewmodel-android`, `lifecycle-viewmodel-compose`, `lifecycle-viewmodel-compose-android`, `lifecycle-viewmodel-ktx`, `lifecycle-viewmodel-savedstate`, `lifecycle-viewmodel-savedstate-android` | 2.10.0 |
| `androidx.loader` | `loader` | 1.0.0 |
| `androidx.navigationevent` | `navigationevent`, `navigationevent-android`, `navigationevent-compose`, `navigationevent-compose-android` | 1.1.0 |
| `androidx.profileinstaller` | `profileinstaller` | 1.4.0 |
| `androidx.savedstate` | `savedstate`, `savedstate-android`, `savedstate-compose`, `savedstate-compose-android`, `savedstate-ktx` | 1.5.0 |
| `androidx.startup` | `startup-runtime` | 1.1.1 |
| `androidx.tracing` | `tracing` | 1.2.0 |
| `androidx.vectordrawable` | `vectordrawable`, `vectordrawable-animated` | 1.1.0 |
| `androidx.versionedparcelable` | `versionedparcelable` | 1.1.1 |
| `androidx.viewpager` | `viewpager` | 1.0.0 |
| `androidx.window` | `window`, `window-core`, `window-core-android` | 1.5.0 |
| `com.google.guava` | `listenablefuture` | 1.0 |
| `org.jetbrains` | `annotations` | 23.0.0 |
| `org.jetbrains.kotlin` | `kotlin-stdlib` | 2.4.21 |
| `org.jetbrains.kotlinx` | `kotlinx-coroutines-android`, `kotlinx-coroutines-bom`, `kotlinx-coroutines-core`, `kotlinx-coroutines-core-jvm` | 1.10.2 |
| `org.jetbrains.kotlinx` | `kotlinx-serialization-bom`, `kotlinx-serialization-core`, `kotlinx-serialization-core-jvm`, `kotlinx-serialization-json`, `kotlinx-serialization-json-jvm` | 1.9.0 |
| `org.jspecify` | `jspecify` | 1.0.0 |

The app declares AndroidX Core KTX 1.17.0. The release graph resolves it to 1.19.0 through a transitive requirement. Debug Compose tooling also resolves Navigation Event to 1.1.1. [Version catalog](gradle/libs.versions.toml)

## Fonts

Geist and Geist Mono are copyright © 2023 Vercel, in collaboration with basement.studio. The fonts and the accompanying license are included in the app. [SIL Open Font License 1.1](third_party/geist/LICENSE.txt)

## Build, preview and test tools

| Component | Version | License | Use |
| --- | --- | --- | --- |
| Gradle and the Gradle wrapper | 9.9.3 | Apache-2.0 | Build tool. The Gradle distribution includes notices for its bundled tools. |
| Android Gradle plugin (`com.android.tools.build:gradle`) | 9.5.3 | Apache-2.0 | Android build and lint |
| Kotlin compiler, Compose compiler plugin and Kotlin serialization compiler plugin | 2.4.21 | Apache-2.0 | Kotlin, Compose and JSON compilation |
| `androidx.compose.ui:ui-tooling`, `ui-tooling-data` and their Android variants | 1.13.0 | Apache-2.0 | Debug preview tooling |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` and its JVM variant | 1.10.2 | Apache-2.0 | JVM coroutine tests |
| `junit:junit` | 4.13.2 | [EPL-1.0](https://www.eclipse.org/legal/epl-v10.html) | JVM unit tests |
| `org.hamcrest:hamcrest-core` | 1.3 | [BSD-3-Clause](https://opensource.org/license/bsd-3-clause) | JUnit assertions |

The workflow uses GitHub's `actions/checkout` and `actions/setup-java` under the MIT license. [Checkout license](https://github.com/actions/checkout/blob/08c6903cd8c0fde910a37f88322edcfb5dd907a8/LICENSE) · [Setup Java license](https://github.com/actions/setup-java/blob/dded0888837ed1f317902acf8a20df0ad188d165/LICENSE)
