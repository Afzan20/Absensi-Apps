package com.example.absensiapps.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat

import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

data class AttendanceLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float
)

class LocationHelper(context: Context) {

    private val appContext = context.applicationContext

    private val fusedLocationClient =
        LocationServices.getFusedLocationProviderClient(appContext)

    fun hasLocationPermission(): Boolean {
        val fineLocation = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarseLocation = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        return fineLocation || coarseLocation
    }

    @SuppressLint("MissingPermission")
    fun getCurrentLocation(
        onResult: (Result<AttendanceLocation>) -> Unit
    ) {
        if (!hasLocationPermission()) {
            onResult(
                Result.failure(
                    SecurityException("Izin lokasi belum diberikan.")
                )
            )
            return
        }

        val cancellationTokenSource = CancellationTokenSource()

        fusedLocationClient.getCurrentLocation(
            Priority.PRIORITY_HIGH_ACCURACY,
            cancellationTokenSource.token
        )
            .addOnSuccessListener { location: Location? ->

                if (location == null) {
                    onResult(
                        Result.failure(
                            Exception(
                                "Lokasi GPS tidak ditemukan. Pastikan GPS aktif."
                            )
                        )
                    )
                    return@addOnSuccessListener
                }

                val result = AttendanceLocation(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    accuracy = location.accuracy
                )

                onResult(Result.success(result))
            }
            .addOnFailureListener { exception ->

                onResult(Result.failure(exception))
            }
    }
}