package com.lbthomas.healthcoach.core

data class OpenSourceAttribution(
    val name: String,
    val version: String? = null,
    val copyright: String,
    val licenseName: String,
    val licenseUrl: String,
    val projectUrl: String
)

object AppInfo {
    const val APP_NAME = "Health Coach"
    val APP_VERSION = AppBuildConfig.APP_VERSION
    const val GITHUB_URL = "https://github.com/bigtlb/healthcoach"
    const val WEBSITE_URL = "https://bigtlb.github.io/healthcoach/"
    const val AUTHOR = "Thomas Baker"
    const val LICENSE_NAME = "Apache License 2.0"
    const val LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0"
    const val MEDICAL_DISCLAIMER =
        "HealthCoach is designed and provided solely for personal health tracking, wellness organization, and informational purposes. HealthCoach is not a certified medical device and does not provide clinical diagnoses, medical advice, treatment plans, or emergency health intervention.\n\nThe clinical classifications (such as American Heart Association blood pressure categories) and metabolic calculations (such as Mifflin-St Jeor BMR and TDEE estimates) provided in this application are general educational references only. Always consult a qualified physician or licensed healthcare professional before making health, dietary, exercise, or medical decisions, or if you have concerns regarding your blood pressure readings, heart rate, or body weight."

    val attributions: List<OpenSourceAttribution> = listOf(
        OpenSourceAttribution(
            name = "Compose Multiplatform & Jetpack Compose",
            version = "1.12.0",
            copyright = "Copyright © 2020-2025 JetBrains s.r.o. and Google LLC",
            licenseName = "Apache-2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            projectUrl = "https://www.jetbrains.com/lp/compose-multiplatform/"
        ),
        OpenSourceAttribution(
            name = "Kotlin & KotlinX (Coroutines, Serialization, DateTime)",
            version = "Kotlin 2.4.20",
            copyright = "Copyright © 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors",
            licenseName = "Apache-2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            projectUrl = "https://github.com/Kotlin"
        ),
        OpenSourceAttribution(
            name = "AndroidX & Jetpack Libraries",
            version = "Activity 1.13.0, Lifecycle 2.11.0",
            copyright = "Copyright © The Android Open Source Project / Google LLC",
            licenseName = "Apache-2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            projectUrl = "https://developer.android.com/jetpack/androidx"
        ),
        OpenSourceAttribution(
            name = "SQLDelight",
            version = "2.3.2",
            copyright = "Copyright © Block, Inc. / Cash App",
            licenseName = "Apache-2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            projectUrl = "https://cashapp.github.io/sqldelight/"
        ),
        OpenSourceAttribution(
            name = "Koin",
            version = "4.2.2",
            copyright = "Copyright © Kotzilla and Arnaud Giuliani",
            licenseName = "Apache-2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            projectUrl = "https://insert-koin.io/"
        ),
        OpenSourceAttribution(
            name = "Vico Charting Library",
            version = "3.3.1",
            copyright = "Copyright © Patryk Goworowski and Patrick Michalik",
            licenseName = "Apache-2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            projectUrl = "https://github.com/patrykandpatrick/vico"
        ),
        OpenSourceAttribution(
            name = "Kermit Logging",
            version = "2.1.0",
            copyright = "Copyright © Touchlab",
            licenseName = "Apache-2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            projectUrl = "https://github.com/touchlab/Kermit"
        ),
        OpenSourceAttribution(
            name = "SLF4J Simple",
            version = "2.0.18",
            copyright = "Copyright © 2004-2025 QOS.ch / Ceki Gülcü",
            licenseName = "MIT",
            licenseUrl = "https://opensource.org/licenses/MIT",
            projectUrl = "https://www.slf4j.org/"
        ),
        OpenSourceAttribution(
            name = "Ktor Framework",
            version = "3.1.1",
            copyright = "Copyright © 2018-2025 JetBrains s.r.o. and Ktor project contributors",
            licenseName = "Apache-2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            projectUrl = "https://ktor.io/"
        ),
        OpenSourceAttribution(
            name = "JmDNS",
            version = "3.5.9",
            copyright = "Copyright © 2002-2023 JmDNS Project and contributors",
            licenseName = "Apache-2.0",
            licenseUrl = "https://www.apache.org/licenses/LICENSE-2.0",
            projectUrl = "https://github.com/jmdns/jmdns"
        ),
        OpenSourceAttribution(
            name = "Outfit Font Family",
            version = null,
            copyright = "Copyright © 2021 The Outfit Project Authors (Rodrigo Fuenzalida / Omnibus-Type)",
            licenseName = "SIL OFL 1.1",
            licenseUrl = "https://openfontlicense.org/",
            projectUrl = "https://github.com/Omnibus-Type/Outfit"
        ),
        OpenSourceAttribution(
            name = "Inter Font Family",
            version = null,
            copyright = "Copyright © 2016-2024 The Inter Project Authors (Rasmus Andersson)",
            licenseName = "SIL OFL 1.1",
            licenseUrl = "https://openfontlicense.org/",
            projectUrl = "https://rsms.me/inter/"
        ),
        OpenSourceAttribution(
            name = "USDA FoodData Central",
            version = "SR Legacy & FNDDS",
            copyright = "Public Domain (U.S. Department of Agriculture, Agricultural Research Service)",
            licenseName = "Public Domain",
            licenseUrl = "https://fdc.nal.usda.gov",
            projectUrl = "https://fdc.nal.usda.gov"
        ),
        OpenSourceAttribution(
            name = "Open Food Facts product data",
            copyright = "Contains data from Open Food Facts, available under the Open Database License (ODbL) 1.0. Individual product contents are available under the Database Contents License (DbCL) 1.0.",
            licenseName = "ODbL 1.0 / DbCL 1.0",
            licenseUrl = "https://openfoodfacts.github.io/documentation/docs/Product-Opener/api/tutorials/license-be-on-the-legal-side",
            projectUrl = "https://world.openfoodfacts.org/"
        )
    )

    const val APACHE_LICENSE_TEXT = """                                 Apache License
                           Version 2.0, January 2004
                        http://www.apache.org/licenses/

   TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

   1. Definitions.

      "License" shall mean the terms and conditions for use, reproduction,
      and distribution as defined by Sections 1 through 9 of this document.

      "Licensor" shall mean the copyright owner or entity authorized by
      the copyright owner that is granting the License.

      "Legal Entity" shall mean the union of the acting entity and all
      other entities that control, are controlled by, or are under common
      control with that entity. For the purposes of this definition,
      "control" means (i) the power, direct or indirect, to cause the
      direction or management of such entity, whether by contract or
      otherwise, or (ii) ownership of fifty percent (50%) or more of the
      outstanding shares, or (iii) beneficial ownership of such entity.

      "You" (or "Your") shall mean an individual or Legal Entity
      exercising permissions granted by this License.

      "Source" form shall mean the preferred form for making modifications,
      including but not limited to software source code, documentation
      source, and configuration files.

      "Object" form shall mean any form resulting from mechanical
      transformation or translation of a Source form, including but
      not limited to compiled object code, generated documentation,
      and conversions to other media types.

      "Work" shall mean the work of authorship, whether in Source or
      Object form, made available under the License, as indicated by a
      copyright notice that is included in or attached to the work.

      "Derivative Works" shall mean any work, whether in Source or Object
      form, that is based on (or derived from) the Work and for which the
      editorial revisions, annotations, elaborations, or other modifications
      represent, as a whole, an original work of authorship.

      "Contribution" shall mean any work of authorship, including
      the original version of the Work and any modifications or additions
      to that Work or Derivative Works thereof, that is intentionally
      submitted to Licensor for inclusion in the Work by the copyright owner
      or by an individual or Legal Entity authorized to submit on behalf of
      the copyright owner.

      "Contributor" shall mean Licensor and any individual or Legal Entity
      on behalf of whom a Contribution has been received by Licensor and
      subsequently incorporated within the Work.

   2. Grant of Copyright License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      copyright license to reproduce, prepare Derivative Works of,
      publicly display, publicly perform, sublicense, and distribute the
      Work and such Derivative Works in Source or Object form.

   3. Grant of Patent License. Subject to the terms and conditions of
      this License, each Contributor hereby grants to You a perpetual,
      worldwide, non-exclusive, no-charge, royalty-free, irrevocable
      (except as stated in this section) patent license to make, have made,
      use, offer to sell, sell, import, and otherwise transfer the Work.

   4. Redistribution. You may reproduce and distribute copies of the
      Work or Derivative Works thereof in any medium, with or without
      modifications, and in Source or Object form, provided that You
      meet the following conditions:

      (a) You must give any other recipients of the Work or
          Derivative Works a copy of this License; and
      (b) You must cause any modified files to carry prominent notices
          stating that You changed the files; and
      (c) You must retain, in the Source form of any Derivative Works
          that You distribute, all copyright, patent, trademark, and
          attribution notices from the Source form of the Work; and
      (d) If the Work includes a "NOTICE" text file as part of its
          distribution, then any Derivative Works that You distribute must
          include a readable copy of the attribution notices contained
          within such NOTICE file.

   5. Submission of Contributions. Unless You explicitly state otherwise,
      any Contribution intentionally submitted for inclusion in the Work
      by You to the Licensor shall be under the terms and conditions of
      this License, without any additional terms or conditions.

   6. Trademarks. This License does not grant permission to use the trade
      names, trademarks, service marks, or product names of the Licensor.

   7. Disclaimer of Warranty. Unless required by applicable law or
      agreed to in writing, Licensor provides the Work on an "AS IS" BASIS,
      WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
      implied, including, without limitation, any warranties or conditions
      of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A
      PARTICULAR PURPOSE.

   8. Limitation of Liability. In no event and under no legal theory,
      whether in tort, contract, or otherwise, shall any Contributor be
      liable to You for damages, including any direct, indirect, special,
      incidental, or consequential damages of any character arising as a
      result of this License or out of the use or inability to use the Work.

   9. Accepting Warranty or Additional Liability. While redistributing
      the Work or Derivative Works thereof, You may choose to offer,
      and charge a fee for, acceptance of support, warranty, indemnity,
      or other liability obligations and/or rights consistent with this License.

    Health Coach
    Copyright 2026 Thomas Baker

    This product includes software developed at
    https://github.com/bigtlb/healthcoach

   Licensed under the Apache License, Version 2.0 (the "License");
   you may not use this file except in compliance with the License.
   You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License."""
}
