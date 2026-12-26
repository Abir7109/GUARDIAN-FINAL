package com.example.ui.screens

enum class LegalDocumentType {
    TERMS,
    PRIVACY,
}

data class LegalSection(
    val heading: String,
    val body: String,
)

data class LegalDocument(
    val title: String,
    val effectiveDate: String,
    val intro: String,
    val sections: List<LegalSection>,
    val fullTextUrl: String,
)

object GuardianLegalDocuments {
    private const val REPOSITORY = "https://github.com/Abir7109/GUARDIAN-FINAL"

    fun get(type: LegalDocumentType, bangla: Boolean): LegalDocument =
        if (bangla) banglaDocument(type) else englishDocument(type)

    private fun englishDocument(type: LegalDocumentType): LegalDocument = when (type) {
        LegalDocumentType.TERMS -> LegalDocument(
            title = "Terms & Conditions",
            effectiveDate = "Effective 18 December 2026",
            intro = "Guardian AI is an independent response companion created by ABIR and Nishat. By ticking the box and continuing, you confirm that you are at least 13, that you accept these Terms, and that you have read the Privacy Policy.",
            sections = listOf(
                LegalSection(
                    "Not an emergency service",
                    "Guardian AI is not the police, 999, a government agency, a bank, a mobile operator, or an emergency service. If anyone is in immediate danger, call 999 first.",
                ),
                LegalSection(
                    "No official actions",
                    "The app never files a General Diary, blocks a SIM, freezes an account, dispatches help, or contacts an authority automatically. Every case file is marked DRAFT ONLY and must be reviewed and submitted by you.",
                ),
                LegalSection(
                    "Your account and authority",
                    "Provide accurate account details and keep your password secure. Register only a device that you own or have lawful authority to protect. Do not use Guard to monitor an adult without their knowledge or consent.",
                ),
                LegalSection(
                    "Acceptable use",
                    "Do not use the app to stalk, harass, threaten, impersonate, send false emergencies, access another person's account, bypass security controls, or break the law. We may suspend access for abuse or security risk.",
                ),
                LegalSection(
                    "Location and emergency contacts",
                    "Guard location sharing requires explicit acknowledgement before Guard can be armed. While Guard is armed, location updates every 3 minutes (and every 10 seconds for up to 5 minutes during an emergency) to Guardian and cannot be disabled until Guard is disarmed. Incident GPS remains optional. Withdrawing Guard consent after disarming clears stored Guard location data and drops queued location-bearing telemetry and SMS on the device. Save an emergency contact only with that person's consent. SMS delivery depends on networks and providers and is not guaranteed.",
                ),
                LegalSection(
                    "AI limitations",
                    "AI answers can be incomplete, outdated, or wrong. They are advisory only and never prove a theft or identify a suspect. Verify every fact, link, and draft before acting.",
                ),
                LegalSection(
                    "Privacy and third parties",
                    "Our Privacy Policy explains what is stored on your phone and what may be shared when you enable cloud sync, AI, location, notifications, or emergency-contact SMS. Third-party providers have their own terms.",
                ),
                LegalSection(
                    "Availability, liability, and changes",
                    "The app is provided as-is and without a guarantee of recovery, protection, or uninterrupted service. To the extent permitted by law, the Guardian AI team is not liable for indirect loss. We may update these Terms; continued use means acceptance.",
                ),
                LegalSection(
                    "Copyright and intellectual property",
                    "Guardian AI, including its name, logo, original code, design, documentation, and content, is Copyright © 2026 RM Abir (ABIR), Nishat, and Shan. All rights reserved. It is proprietary software: no permission is granted to copy, modify, distribute, sell, or create derivative works without written permission. Viewing or downloading the public repository grants no license. Third-party components remain under their own licenses.",
                ),
                LegalSection(
                    "Contact",
                    "Questions or account deletion requests: github.com/Abir7109/GUARDIAN-FINAL/issues.",
                ),
            ),
            fullTextUrl = "$REPOSITORY#terms-and-conditions",
        )

        LegalDocumentType.PRIVACY -> LegalDocument(
            title = "Privacy Policy",
            effectiveDate = "Effective 15 December 2026",
            intro = "This summary explains how Guardian AI handles your data. The full policy is available in the project repository and forms part of these Terms.",
            sections = listOf(
                LegalSection(
                    "On your device",
                    "Incident records, case drafts, evidence notes, Guard events, and the optional IMEI vault are stored locally. IMEI values are encrypted with Android Keystore AES-GCM and masked in the interface.",
                ),
                LegalSection(
                    "Account data",
                    "If you register, we collect your name, email, optional phone number, language, and a password hash. Passwords are never stored in plaintext, and session tokens are encrypted on the device.",
                ),
                LegalSection(
                    "Security logs",
                    "Sign-in attempts, failed password attempts, blocked sign-ins, admin-panel visits, and other audited actions record the account or attempted email, time, IP address and forwarding source, browser or app user-agent, and request path. Passwords and tokens are never logged. Authorized admins and reviewers can read these records for security and abuse investigations.",
                ),
                LegalSection(
                    "Only with consent",
                    "Guard location sharing requires explicit acknowledgement before arming and continues while Guard is armed until it is disarmed; it is not a continuous movement trail. Incident GPS, dashboard sync, cloud AI, push notifications, and emergency-contact SMS remain separate choices. When Guard location sharing is active, the latest point is sent while Guard is armed, not a continuous location trail.",
                ),
                LegalSection(
                    "AI and service providers",
                    "External AI requests go to Groq or Google Gemini. Before sending, we redact 15-digit IMEIs, Bangladesh phone numbers, and precise coordinates. Data may be processed outside Bangladesh, and free-tier providers may use prompts under their own terms. Do not submit unnecessary sensitive information.",
                ),
                LegalSection(
                    "What we never do",
                    "We do not sell your data, show advertising, use your personal data to train our own models, upload your contact list, read your full SMS inbox for analytics, or build a continuous location trail.",
                ),
                LegalSection(
                    "Retention and deletion",
                    "Account and profile data remain until you delete your account or an administrator purges it. Incidents remain until you delete them. Intruder-photo links expire after 24 hours, emergency links after 72 hours, and tester logs after 14 days. You can delete your account in the app or contact us.",
                ),
                LegalSection(
                    "Your rights and controls",
                    "You can review or export your data, correct your profile, withdraw consent, revoke an emergency-contact share, and request account deletion. Guard location-sharing consent can be withdrawn after Guard is disarmed; revoking server consent also clears stored Guard location fields and queued location commands. We may need to verify your identity before acting on a request.",
                ),
                LegalSection(
                    "Security and children",
                    "We use transport security, encryption, role-based access, and audit logs, but no system is perfectly secure. Guardian AI is not for children under 13. If you are 13–17, use it only with parent or guardian consent and supervision.",
                ),
                LegalSection(
                    "Contact",
                    "Privacy questions or deletion requests: github.com/Abir7109/GUARDIAN-FINAL/issues.",
                ),
            ),
            fullTextUrl = "$REPOSITORY#privacy-policy",
        )
    }

    private fun banglaDocument(type: LegalDocumentType): LegalDocument = when (type) {
        LegalDocumentType.TERMS -> LegalDocument(
            title = "শর্তাবলি ও নিয়মাবলি",
            effectiveDate = "কার্যকর: ১৮ ডিসেম্বর ২০২৬",
            intro = "Guardian AI হলো ABIR ও Nishat-এর তৈরি একটি স্বাধীন সহায়ক অ্যাপ। টিক দিয়ে সাইন ইন বা নিবন্ধন করার মাধ্যমে আপনি নিশ্চিত করছেন যে আপনার বয়স অন্তত ১৩ বছর, আপনি এই শর্তাবলি মেনে নিচ্ছেন এবং গোপনীয়তা নীতি পড়েছেন।",
            sections = listOf(
                LegalSection(
                    "জরুরি সেবা নয়",
                    "Guardian AI পুলিশ, ৯৯৯, সরকারি সংস্থা, ব্যাংক, মোবাইল অপারেটর বা জরুরি সেবা নয়। কেউ তাৎক্ষণিক বিপদে থাকলে আগে ৯৯৯-এ কল করুন।",
                ),
                LegalSection(
                    "কোনো সরকারি পদক্ষেপ নয়",
                    "অ্যাপটি স্বয়ংক্রিয়ভাবে জিডি দায়ের, সিম ব্লক, অ্যাকাউন্ট ফ্রিজ, সহায়তা পাঠানো বা কোনো কর্তৃপক্ষের সঙ্গে যোগাযোগ করে না। প্রতিটি কেস ফাইল DRAFT ONLY; আপনার যাচাই ও জমা দেওয়ার আগে তা খসড়া।",
                ),
                LegalSection(
                    "অ্যাকাউন্ট ও অনুমতি",
                    "সঠিক তথ্য দিন এবং পাসওয়ার্ড গোপন রাখুন। শুধু আপনার মালিকানাধীন বা বৈধভাবে সুরক্ষার অধিকার আছে এমন ডিভাইস নিবন্ধন করুন। কারও অজান্তে তাকে নজরদারি করতে Guard ব্যবহার করবেন না।",
                ),
                LegalSection(
                    "গ্রহণযোগ্য ব্যবহার",
                    "স্টকিং, হয়রানি, হুমকি, ছদ্মবেশ, ভুয়া জরুরি সংকেত, অন্যের অ্যাকাউন্টে প্রবেশ, নিরাপত্তা নিয়ন্ত্রণ এড়ানো বা আইন ভাঙতে অ্যাপটি ব্যবহার করবেন না। অপব্যবহার বা নিরাপত্তা ঝুঁকিতে আমরা অ্যাক্সেস বন্ধ করতে পারি।",
                ),
                LegalSection(
                    "লোকেশন ও জরুরি যোগাযোগ",
                    "লোকেশন শেয়ারিং ঐচ্ছিক এবং যেকোনো সময় বন্ধ করা যায়। সংশ্লিষ্ট ব্যক্তির সম্মতি নিয়ে জরুরি যোগাযোগ সংরক্ষণ করুন। নেটওয়ার্ক ও প্রদানকারীর কারণে এসএমএস পৌঁছানো নিশ্চিত নয়।",
                ),
                LegalSection(
                    "AI-এর সীমাবদ্ধতা",
                    "AI-এর উত্তর অসম্পূর্ণ, পুরোনো বা ভুল হতে পারে। এটি শুধু পরামর্শ; চুরি প্রমাণ করে না বা সন্দেহভাজন ব্যক্তিকে চিহ্নিত করে না। কোনো পদক্ষেপ নেওয়ার আগে তথ্য, লিংক ও খসড়া যাচাই করুন।",
                ),
                LegalSection(
                    "গোপনীয়তা ও তৃতীয় পক্ষ",
                    "আপনার ফোনে কী সংরক্ষিত হয় এবং ক্লাউড সিঙ্ক, AI, লোকেশন, নোটিফিকেশন বা জরুরি এসএমএস চালু করলে কী শেয়ার হতে পারে, তা গোপনীয়তা নীতিতে ব্যাখ্যা করা আছে। তৃতীয় পক্ষের নিজস্ব শর্ত প্রযোজ্য।",
                ),
                LegalSection(
                    "উপলব্ধতা, দায় ও পরিবর্তন",
                    "অ্যাপটি যেমন আছে তেমনই দেওয়া হয়; ফোন উদ্ধার, সুরক্ষা বা নিরবচ্ছিন্ন সেবার কোনো নিশ্চয়তা নেই। আইন যতটা অনুমোদন করে, পরোক্ষ ক্ষতির জন্য Guardian AI দল দায়ী নয়। শর্তাবলি বদলাতে পারে; ব্যবহার চালিয়ে গেলে নতুন শর্ত মানা হয়েছে বলে ধরা হবে।",
                ),
                LegalSection(
                    "কপিরাইট ও মেধাস্বত্ব",
                    "Guardian AI-এর নাম, লোগো, মূল কোড, ডিজাইন, ডকুমেন্টেশন ও কনটেন্টের কপিরাইট © ২০২৬ RM Abir (ABIR), Nishat ও Shan-এর। সর্বস্বত্ব সংরক্ষিত। এটি প্রোপ্রাইটারি সফটওয়্যার: লিখিত অনুমতি ছাড়া কপি, পরিবর্তন, বিতরণ, বিক্রি বা ডেরিভেটিভ কাজ তৈরির কোনো অনুমতি দেওয়া হয়নি। পাবলিক রিপোজিটরি দেখা বা ডাউনলোড করলে কোনো লাইসেন্স পাওয়া যায় না। তৃতীয় পক্ষের উপাদান তাদের নিজস্ব লাইসেন্সের অধীন।",
                ),
                LegalSection(
                    "যোগাযোগ",
                    "প্রশ্ন বা অ্যাকাউন্ট মুছে ফেলার অনুরোধ: github.com/Abir7109/GUARDIAN-FINAL/issues.",
                ),
            ),
            fullTextUrl = "$REPOSITORY#terms-and-conditions",
        )

        LegalDocumentType.PRIVACY -> LegalDocument(
            title = "গোপনীয়তা নীতি",
            effectiveDate = "কার্যকর: ১৫ ডিসেম্বর ২০২৬",
            intro = "এই সারসংক্ষেপে বলা হয়েছে Guardian AI আপনার তথ্য কীভাবে ব্যবহার করে। সম্পূর্ণ নীতি প্রকল্পের রিপোজিটরিতে আছে এবং এই শর্তাবলির অংশ।",
            sections = listOf(
                LegalSection(
                    "আপনার ডিভাইসে",
                    "ঘটনার রেকর্ড, কেস খসড়া, প্রমাণের নোট, Guard ইভেন্ট এবং ঐচ্ছিক IMEI ভল্ট ফোনে সংরক্ষিত থাকে। IMEI Android Keystore AES-GCM দিয়ে এনক্রিপ্ট করা এবং ইন্টারফেসে মাস্ক করা থাকে।",
                ),
                LegalSection(
                    "অ্যাকাউন্টের তথ্য",
                    "নিবন্ধন করলে নাম, ইমেইল, ঐচ্ছিক ফোন, ভাষা এবং পাসওয়ার্ডের হ্যাশ সংরক্ষিত হয়। পাসওয়ার্ড প্লেইন টেক্সটে রাখা হয় না; সেশন টোকেন ডিভাইসে এনক্রিপ্টেড থাকে।",
                ),
                LegalSection(
                    "নিরাপত্তা লগ",
                    "সাইন-ইন প্রচেষ্টা, ভুল পাসওয়ার্ডের চেষ্টা, ব্লকড সাইন-ইন, অ্যাডমিন প্যানেলের ভিজিট ও অন্যান্য অডিটেড কাজের সময় অ্যাকাউন্ট বা চেষ্টা করা ইমেইল, সময়, আইপি ঠিকানা ও ফরওয়ার্ডিং সোর্স, ব্রাউজার/অ্যাপের ইউজার-এজেন্ট এবং অনুরোধের পাথ সংরক্ষণ করা হয়। পাসওয়ার্ড বা টোকেন কখনও লগ করা হয় না। নিরাপত্তা ও অপব্যবহার তদন্তের জন্য অনুমোদিত অ্যাডমিন ও রিভিউয়াররা এই রেকর্ড দেখতে পারেন।",
                ),
                LegalSection(
                    "শুধু সম্মতিতে",
                    "ড্যাশবোর্ড সিঙ্ক, ক্লাউড AI, লোকেশন শেয়ারিং, পুশ নোটিফিকেশন ও জরুরি যোগাযোগে এসএমএস—সবগুলো আলাদা সম্মতি। Guard সক্রিয় ও শেয়ারিং চালু থাকলে শুধু সর্বশেষ লোকেশন পয়েন্ট পাঠানো হয়; ধারাবাহিক ট্রেইল নয়।",
                ),
                LegalSection(
                    "AI ও সেবা প্রদানকারী",
                    "বাইরের AI অনুরোধ Groq বা Google Gemini-তে যায়। পাঠানোর আগে ১৫-সংখ্যার IMEI, বাংলাদেশি ফোন নম্বর ও সূক্ষ্ম লোকেশন মাস্ক করা হয়। তথ্য বাংলাদেশের বাইরে প্রক্রিয়া হতে পারে; ফ্রি-টিয়ার প্রদানকারীরা তাদের শর্তে তথ্য ব্যবহার করতে পারে। অপ্রয়োজনীয় সংবেদনশীল তথ্য দেবেন না।",
                ),
                LegalSection(
                    "আমরা যা করি না",
                    "আমরা তথ্য বিক্রি করি না, বিজ্ঞাপন দেখাই না, নিজেদের মডেল প্রশিক্ষণে ব্যবহার করি না, কন্টাক্ট লিস্ট আপলোড করি না, সম্পূর্ণ এসএমএস ইনবক্স পড়ি না এবং ধারাবাহিক লোকেশন ট্রেইল তৈরি করি না।",
                ),
                LegalSection(
                    "সংরক্ষণ ও মুছে ফেলা",
                    "অ্যাকাউন্ট ও প্রোফাইল আপনি মুছে ফেলার বা অ্যাডমিন purge করা পর্যন্ত; ঘটনা আপনি মুছে ফেলার পর্যন্ত; ইন্ট্রুডার ফটোর লিংক ২৪ ঘণ্টা; জরুরি লিংক ৭২ ঘণ্টা; টেস্টার লগ ১৪ দিন। অ্যাপ থেকে অ্যাকাউন্ট মুছুন বা আমাদের জানান।",
                ),
                LegalSection(
                    "আপনার নিয়ন্ত্রণ ও অধিকার",
                    "আপনি সম্মতি প্রত্যাহার, জরুরি যোগাযোগের শেয়ার বাতিল, তথ্য দেখা বা এক্সপোর্ট, প্রোফাইল সংশোধন, অ্যাকাউন্ট মুছে ফেলা বা অভিযোগ করতে পারেন। পরিচয় যাচাই প্রয়োজন হতে পারে।",
                ),
                LegalSection(
                    "নিরাপত্তা ও শিশু",
                    "আমরা TLS, এনক্রিপশন, রোল-ভিত্তিক অ্যাক্সেস ও অডিট লগ ব্যবহার করি; তবে কোনো সিস্টেমই সম্পূর্ণ নিরাপদ নয়। অ্যাপটি ১৩ বছরের কম বয়সীদের জন্য নয়। ১৩–১৭ বছর হলে অভিভাবকের সম্মতি ও তত্ত্বাবধানে ব্যবহার করুন।",
                ),
                LegalSection(
                    "যোগাযোগ",
                    "গোপনীয়তা বা তথ্য মুছে ফেলার অনুরোধ: github.com/Abir7109/GUARDIAN-FINAL/issues.",
                ),
            ),
            fullTextUrl = "$REPOSITORY#privacy-policy",
        )
    }
}
