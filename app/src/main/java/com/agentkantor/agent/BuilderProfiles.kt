package com.agentkantor.agent

/**
 * Data contoh / placeholder untuk keputusan terbuka §10 fitur-v1
 * butir 1–3 (email, status terakhir, dan isi prompt shortcut final
 * 5 akun pembangun).
 *
 * PENTING: Semua nilai di bawah ini adalah PLACEHOLDER dan bukan
 * data sungguhan. Email dikosongkan sengaja — jangan tampilkan
 * email karangan sebagai data sungguhan. Akun 1/Rizki yang mengunci
 * data final; Akun 4 cukup memakai struktur data ini dan mengganti
 * isinya saat data final tersedia, tanpa mengubah kode lain.
 *
 * Keputusan terbuka §10 lainnya yang memengaruhi backend:
 * - Butir 4 (riwayat gagal/dibatalkan): diasumsikan disimpan juga
 *   (lihat catatan di GeminiSettings.kt).
 * - Butir 5 (tombol Bagikan): diasumsikan v1.1; tidak ada fungsi
 *   berbagi di backend v1.
 * - Butir 6 (package & identitas visual): package = com.agentkantor
 *   (diberikan di chat Akun 3 ini); identitas visual tidak berdampak
 *   pada backend dan tidak ada di file ini.
 */
data class BuilderProfile(
    val role: String,
    val email: String,
    val statusTerakhir: String,
    val promptTemplate: String
)

object BuilderProfilesPlaceholder {

    const val PLACEHOLDER_NOTICE: String =
        "Data profil belum dikunci Akun 1. Jangan tampilkan nilai placeholder sebagai data sungguhan."

    private fun promptFor(role: String): String {
        return "Kamu adalah $role untuk proyek AgentKantor. " +
            "Repo: https://github.com/sahonline/AgentKantor. " +
            "Baca PROJECT.md, docs/spesifikasi-agent.md, dan docs/fitur-v1.md sebelum bekerja. " +
            "Jangan ubah arsitektur tanpa izin Akun 1 (Koordinator). " +
            "Setiap selesai tugas, pakai format Serah Terima. " +
            "[Isi prompt final menunggu penguncian Akun 1.]"
    }

    val profiles: List<BuilderProfile> = listOf(
        BuilderProfile(
            role = "Akun 1 — Koordinator / Arsitek",
            email = "",
            statusTerakhir = "Belum dikunci oleh Akun 1",
            promptTemplate = promptFor("Akun 1 — Koordinator / Arsitek")
        ),
        BuilderProfile(
            role = "Akun 2 — Periset / Perencana / Spesifikasi",
            email = "",
            statusTerakhir = "Belum dikunci oleh Akun 1",
            promptTemplate = promptFor("Akun 2 — Periset / Perencana / Spesifikasi")
        ),
        BuilderProfile(
            role = "Akun 3 — Backend / Agent Engine",
            email = "",
            statusTerakhir = "Belum dikunci oleh Akun 1",
            promptTemplate = promptFor("Akun 3 — Backend / Agent Engine")
        ),
        BuilderProfile(
            role = "Akun 4 — Frontend Android / UI",
            email = "",
            statusTerakhir = "Belum dikunci oleh Akun 1",
            promptTemplate = promptFor("Akun 4 — Frontend Android / UI")
        ),
        BuilderProfile(
            role = "Akun 5 — Tester / Integrator / Build",
            email = "",
            statusTerakhir = "Belum dikunci oleh Akun 1",
            promptTemplate = promptFor("Akun 5 — Tester / Integrator / Build")
        )
    )
}
