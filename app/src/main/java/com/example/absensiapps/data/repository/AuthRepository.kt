package com.example.absensiapps.data.repository

import com.example.absensiapps.data.model.UserProfile
import com.example.absensiapps.data.remote.SupabaseClientProvider

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class AuthRepository(
    private val supabase: SupabaseClient =
        SupabaseClientProvider.client
) {

    // =====================================
    // LOGIN
    // =====================================

    suspend fun login(
        email: String,
        password: String
    ): UserProfile {

        // 1. Login menggunakan Supabase Auth
        supabase.auth.signInWith(Email) {

            this.email = email
            this.password = password

        }

        // 2. Mengambil ID pengguna yang login
        val userId = supabase.auth.currentUserOrNull()?.id
            ?: throw Exception("Sesi login tidak ditemukan.")

        // 3. Mengambil profil berdasarkan ID pengguna
        val profile = supabase.from("profiles")
            .select(
                columns = Columns.list(
                    "id",
                    "full_name",
                    "role"
                )
            ) {
                filter {
                    eq("id", userId)
                }
            }
            .decodeSingle<UserProfile>()

        // 4. Memeriksa role pengguna
        if (profile.role != "admin" &&
            profile.role != "employee"
        ) {
            supabase.auth.signOut()

            throw Exception("Role pengguna tidak dikenali.")
        }

        // 5. Mengembalikan profil pengguna
        return profile
    }

    // =====================================
    // GET ACCESS TOKEN
    // =====================================

    suspend fun getAccessToken(): String {
        return supabase.auth.currentAccessTokenOrNull()
            ?: throw Exception("Access token tidak ditemukan. Silakan login ulang.")
    }

    // =====================================
    // CREATE WORK SCHEDULE WEEK
    // =====================================

    suspend fun createScheduleWeek(
        weekStart: String
    ): String {

        val response = supabase.functions.invoke(
            function = "manage-work-schedule",
            body = buildJsonObject {
                put("action", "create_week")
                put("week_start", weekStart)
            }
        )

        return response.bodyAsText()
    }

    // =====================================
    // DELETE WORK SCHEDULE WEEK
    // =====================================

    suspend fun deleteScheduleWeek(
        weekStart: String
    ): String {

        val response = supabase.functions.invoke(
            function = "manage-work-schedule",
            body = buildJsonObject {
                put("action", "delete_week")
                put("week_start", weekStart)
            }
        )

        return response.bodyAsText()
    }

    // =====================================
    // SAVE WORK SCHEDULE ASSIGNMENTS
    // =====================================

    suspend fun saveScheduleAssignments(
        weekStart: String,
        assignments: JsonArray
    ): String {

        val response = supabase.functions.invoke(
            function = "manage-work-schedule",
            body = buildJsonObject {
                put("action", "save_assignments")
                put("week_start", weekStart)
                put("assignments", assignments)
            }
        )

        return response.bodyAsText()
    }

    suspend fun publishScheduleWeek(
        weekStart: String
    ): String {

        val response = supabase.functions.invoke(
            function = "manage-work-schedule",
            body = buildJsonObject {
                put("action", "publish_week")
                put("week_start", weekStart)
            }
        )

        return response.bodyAsText()
    }

    suspend fun getScheduleWeeks(): String {
        val response = supabase.functions.invoke(
            function = "manage-work-schedule",
            body = buildJsonObject {
                put("action", "list_weeks")
            }
        )

        return response.bodyAsText()
    }

    suspend fun getScheduleWeek(weekStart: String): String {
        val response = supabase.functions.invoke(
            function = "manage-work-schedule",
            body = buildJsonObject {
                put("action", "get_week")
                put("week_start", weekStart)
            }
        )

        return response.bodyAsText()
    }

    // =====================================
    // LOGOUT
    // =====================================

    suspend fun logout() {

        supabase.auth.signOut()

    }
}