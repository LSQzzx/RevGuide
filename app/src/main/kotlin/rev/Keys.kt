package rev

import com.sun.jna.*
import com.sun.jna.ptr.*

interface Security : Library {
    fun SecKeychainFindGenericPassword(
        chain: Pointer?,
        sn: Int,
        s: ByteArray,
        an: Int,
        a: ByteArray,
        n: IntByReference,
        data: PointerByReference,
        item: PointerByReference,
    ): Int

    fun SecKeychainAddGenericPassword(
        chain: Pointer?,
        sn: Int,
        s: ByteArray,
        an: Int,
        a: ByteArray,
        n: Int,
        data: ByteArray,
        item: Pointer?,
    ): Int

    fun SecKeychainItemModifyAttributesAndData(
        item: Pointer,
        attr: Pointer?,
        n: Int,
        data: ByteArray,
    ): Int

    fun SecKeychainItemFreeContent(attr: Pointer?, data: Pointer): Int

    fun SecKeychainItemDelete(item: Pointer): Int
}

interface CoreFoundation : Library {
    fun CFRelease(ref: Pointer)
}

object Keys {
    private val sec by lazy { Native.load("Security", Security::class.java) }
    private val cf by lazy { Native.load("CoreFoundation", CoreFoundation::class.java) }

    fun access(p: Profile, replacement: String? = null): String {
        val service = "RevGuide".toByteArray()
        val account = (p.id + "@" + p.endpoint).toByteArray()
        val n = IntByReference()
        val data = PointerByReference()
        val item = PointerByReference()
        val result =
            sec.SecKeychainFindGenericPassword(
                null,
                service.size,
                service,
                account.size,
                account,
                n,
                data,
                item,
            )
        if (result == -25300) {
            if (!replacement.isNullOrEmpty()) {
                val b = replacement.toByteArray()
                check(
                    sec.SecKeychainAddGenericPassword(
                        null,
                        service.size,
                        service,
                        account.size,
                        account,
                        b.size,
                        b,
                        null,
                    ) == 0
                ) {
                    "Keychain write failed"
                }
            }
            return ""
        }
        check(result == 0) { "Keychain: $result" }
        try {
            if (replacement == null) return String(data.value.getByteArray(0, n.value))
            val bytes = replacement.toByteArray()
            check(
                (if (bytes.isEmpty()) sec.SecKeychainItemDelete(item.value)
                else
                    sec.SecKeychainItemModifyAttributesAndData(
                        item.value,
                        null,
                        bytes.size,
                        bytes,
                    )) == 0
            )
            return ""
        } finally {
            sec.SecKeychainItemFreeContent(null, data.value)
            cf.CFRelease(item.value)
        }
    }
}
