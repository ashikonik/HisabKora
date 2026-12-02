package com.hisabkora.app.data.api

import com.hisabkora.app.data.api.dto.AuthResponse
import com.hisabkora.app.data.api.dto.ChangePasswordRequest
import com.hisabkora.app.data.api.dto.HealthDto
import com.hisabkora.app.data.api.dto.LoginRequest
import com.hisabkora.app.data.api.dto.OkResponse
import com.hisabkora.app.data.api.dto.RecoveryCodeResponse
import com.hisabkora.app.data.api.dto.RegisterRequest
import com.hisabkora.app.data.api.dto.ResetPasswordRequest
import com.hisabkora.app.data.api.dto.ResetPasswordResponse
import com.hisabkora.app.data.api.dto.SyncRequest
import com.hisabkora.app.data.api.dto.SyncResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

/**
 * The two endpoints the app calls. The base URL is `BuildConfig.API_BASE_URL`
 * and the [com.hisabkora.app.data.network.AuthInterceptor] decorates
 * `/api/v1/transactions*` with the bearer token; the auth and health paths
 * are intentionally un-touched.
 *
 * All endpoints return [Response] so the caller can read both the status
 * code and the body — that is what allows [com.hisabkora.app.data.repo.
 * RetrofitSyncRepository] to map a 401 to `SyncError.InvalidCredentials`
 * rather than "Something went wrong".
 */
interface HisabKoraApi {

    /** Always 201 on success, 409 on taken email, 400 on invalid input. */
    @POST("api/v1/auth/register")
    suspend fun register(@Body body: RegisterRequest): Response<AuthResponse>

    /** Always 200 on success, 401 on bad creds, 400 on invalid input. */
    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequest): Response<AuthResponse>

    @POST("api/v1/auth/reset-password")
    suspend fun resetPassword(@Body body: ResetPasswordRequest): Response<ResetPasswordResponse>

    @POST("api/v1/auth/regenerate-recovery")
    suspend fun regenerateRecovery(@Header("Authorization") authorization: String): Response<RecoveryCodeResponse>

    @POST("api/v1/auth/change-password")
    suspend fun changePassword(
        @Header("Authorization") authorization: String,
        @Body body: ChangePasswordRequest,
    ): Response<OkResponse>

    /**
     * Bulk delta replication. The same call handles push (changes the
     * device wants server to apply) and pull (rows the server has that
     * the device may not yet know about); the response separates the
     * two via the `applied` vs `transactions` arrays.
     */
    @POST("api/v1/transactions/sync")
    suspend fun sync(@Body body: SyncRequest): Response<SyncResponse>

    /**
     * Liveness probe used by the auth screen to distinguish "backend
     * down" from "wrong password". The backend treats `/health` as
     * JWT-exempt (it is matched and skipped by the `onRequest` hook
     * in `backend/src/routes/transactions.ts`).
     */
    @GET("api/v1/health")
    suspend fun health(): Response<HealthDto>
}
