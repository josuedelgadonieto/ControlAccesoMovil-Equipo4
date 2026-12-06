package com.controlacceso.appmovil.domain

import java.util.UUID

/**
 * Access request sent to a specific door (Exterior or Interior).
 * Keeps the idempotency UUID to check its status after a temporary network loss.
 */
data class AccessRequest(
    val id: UUID,
    val door: AccessDoor,
    val status: RequestStatus = RequestStatus.PENDING,
    val result: AccessResult? = null
) {
    fun isFinished(): Boolean =
        status == RequestStatus.COMPLETED || status == RequestStatus.EXPIRED

    fun withUpdate(
        newStatus: RequestStatus,
        newResult: AccessResult?
    ): AccessRequest = copy(status = newStatus, result = newResult)
}
