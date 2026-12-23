package moe.shizuku.api

import android.os.IBinder
import android.os.Parcel
import android.os.Parcelable

/**
 * Wire-compatible Parcelable container used by the Shizuku server when delivering
 * its [IBinder] to `${applicationId}.shizuku` via [android.content.ContentProvider.call].
 *
 * Package and class name must remain `moe.shizuku.api.BinderContainer` (kept in proguard-rules.pro).
 */
class BinderContainer(
    @JvmField var binder: IBinder?,
) : Parcelable {

    constructor(parcel: Parcel) : this(parcel.readStrongBinder())

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeStrongBinder(binder)
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<BinderContainer> = object : Parcelable.Creator<BinderContainer> {
            override fun createFromParcel(source: Parcel): BinderContainer = BinderContainer(source)
            override fun newArray(size: Int): Array<BinderContainer?> = arrayOfNulls(size)
        }
    }
}
