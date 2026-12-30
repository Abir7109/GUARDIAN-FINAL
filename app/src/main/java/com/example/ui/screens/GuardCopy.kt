package com.example.ui.screens

object GuardCopy {
    fun eyebrow(bn: Boolean) = if (bn) "সক্রিয় ডিভাইস সুরক্ষা" else "ACTIVE DEVICE DEFENCE"
    fun title(bn: Boolean) = if (bn) "Guardian Guard" else "Guardian Guard"
    fun subtitle(bn: Boolean) = if (bn) {
        "অফলাইন চুরি সুরক্ষা"
    } else {
        "Offline theft protection"
    }

    fun armed(bn: Boolean) = if (bn) "সক্রিয়" else "ARMED"
    fun disarmed(bn: Boolean) = if (bn) "নিষ্ক্রিয়" else "DISARMED"
    fun arm(bn: Boolean) = if (bn) "গার্ড চালু করুন" else "Arm Guard"
    fun disarm(bn: Boolean) = if (bn) "গার্ড বন্ধ করুন" else "Disarm Guard"
    fun setup(bn: Boolean) = if (bn) "গার্ড সেটআপ" else "Set Up Guard"

    fun locationSharingDisclosure(bn: Boolean): String = if (bn) {
        "গার্ড সক্রিয় থাকলে প্রতি ৩ মিনিটে আপনার অবস্থান Guardian সার্ভারে পাঠানো হয়। " +
            "জরুরি অবস্থায় প্রতি ১০ সেকেন্ডে ৫ মিনিট পর্যন্ত হালনাগাদ হয় এবং " +
            "রিভিউয়ার/অ্যাডমিন এটি দেখতে পারেন। গার্ড নিষ্ক্রিয় না করা পর্যন্ত " +
            "লোকেশন শেয়ারিং বন্ধ করা যায় না।"
    } else {
        "While Guard is armed, your location is sent to Guardian every 3 minutes. " +
            "During an emergency it updates every 10 seconds for up to 5 minutes, " +
            "and reviewers/admins can see it. This cannot be disabled while Guard remains armed."
    }

    fun permissionLabel(type: String, bn: Boolean): String = when (type) {
        "essential" -> if (bn) "SMS, লোকেশন ও নোটিফিকেশন" else "SMS, location & notifications"
        "background" -> if (bn) "ব্যাকগ্রাউন্ড লোকেশন" else "Background location"
        "fullscreen" -> if (bn) "ফুল-স্ক্রিন অ্যালার্ম" else "Full-screen alarm"
        "overlay" -> if (bn) "ওভারলে অনুমতি" else "Display over other apps"
        "battery" -> if (bn) "ব্যাটারি অপটিমাইজেশন বন্ধ" else "Battery optimisation exempt"
        "listener" -> if (bn) "নোটিফিকেশন রিপ্লাই অ্যাক্সেস" else "Notification reply access"
        "accessibility" -> if (bn) "পাওয়ার-অফ সুরক্ষা" else "Power-off protection"
        "admin" -> if (bn) "ডিভাইস অ্যাডমিন" else "Device admin"
        else -> type
    }

    fun eventLabel(eventType: String, bn: Boolean): String = when (eventType) {
        "guard_armed" -> if (bn) "গার্ড চালু" else "Guard armed"
        "guard_disarmed" -> if (bn) "গার্ড বন্ধ" else "Guard disarmed"
        "guard_trigger" -> if (bn) "সতর্কতা ট্রিগার" else "Trigger detected"
        "guard_siren_started" -> if (bn) "সাইরেন চালু" else "Siren started"
        "guard_siren_stopped" -> if (bn) "সাইরেন বন্ধ" else "Siren stopped"
        "guard_pin_success" -> if (bn) "পিন সফল" else "PIN accepted"
        "guard_pin_failed" -> if (bn) "ভুল পিন" else "PIN rejected"
        "guard_pin_lockout" -> if (bn) "পিন লকআউট" else "PIN locked"
        "guard_location_sent" -> if (bn) "লোকেশন পাঠানো হয়েছে" else "Location sent"
        "guard_boot_restart" -> if (bn) "বুটের পর পুনরায় চালু" else "Restarted after boot"
        "guard_shutdown" -> if (bn) "শাটডাউন" else "Shutdown observed"
        "guard_permission_missing" -> if (bn) "অনুমতি প্রয়োজন" else "Permission required"
        "guard_device_admin" -> if (bn) "ডিভাইস অ্যাডমিন" else "Device admin"
        "guard_test_siren" -> if (bn) "সাইরেন টেস্ট" else "Siren test"
        "guard_lockdown_engaged" -> if (bn) "লকডাউন চালু" else "Lockdown engaged"
        "guard_lockdown_degraded" -> if (bn) "লকডাউন সীমিত" else "Lockdown degraded"
        "guard_incident_created" -> if (bn) "ইনসিডেন্ট তৈরি" else "Incident created"
        "guard_auto_reply" -> if (bn) "স্বয়ংক্রিয় রিপ্লাই" else "Auto reply sent"
        "guard_chat_reply_failed" -> if (bn) "চ্যাট রিপ্লাই ব্যর্থ" else "Chat reply failed"
        "guard_contacts_alerted" -> if (bn) "পরিচিতদের সতর্কতা" else "Contacts alerted"
        "guard_intruder_photos" -> if (bn) "ট্রিগার ছবি" else "Alert photos"
        "guard_power_menu_dismissed" -> if (bn) "পাওয়ার মেনু বন্ধ" else "Power menu dismissed"
        "guard_power_shield_bypassed" -> if (bn) "পাওয়ার-অফ সুরক্ষা বাইপাস" else "Power-off shield bypassed"
        "guard_hardware_button_blocked" -> if (bn) "হার্ডওয়্যার বাটন ব্লক" else "Hardware button blocked"
        "guard_volume_key_blocked" -> if (bn) "ভলিউম কী ব্লক" else "Volume key blocked"
        "guard_sim_removed" -> if (bn) "সিম খুলে ফেলা হয়েছে" else "SIM removed"
        "guard_sim_changed" -> if (bn) "সিম পরিবর্তন" else "SIM changed"
        "guard_usb_connected" -> if (bn) "ইউএসবি সংযোগ শনাক্ত" else "USB connection detected"
        "guard_usb_blocked" -> if (bn) "ইউএসবি সংযোগ ব্লক" else "USB connection blocked"
        else -> eventType.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    fun sourceLabel(source: String, bn: Boolean): String = when (source) {
        "sms" -> if (bn) "জরুরি SMS" else "Emergency SMS"
        "notification" -> if (bn) "বার্তা নোটিফিকেশন" else "Message notification"
        "pocket" -> if (bn) "পকেট সেন্সর" else "Pocket sensor"
        "charger" -> if (bn) "চার্জার খুলে ফেলা" else "Charger removed"
        "sim" -> if (bn) "সিম পরিবর্তন" else "SIM changed"
        "usb" -> if (bn) "ইউএসবি সংযোগ" else "USB connection"
        "power" -> if (bn) "পাওয়ার মেনু" else "Power menu"
        "manual" -> if (bn) "ম্যানুয়াল" else "Manual"
        else -> source
    }
}
