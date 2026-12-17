package dev.aurora.toolkit.data

import dev.aurora.toolkit.AppPackage

internal enum class PackageBrand(val label: String, private vararg val namespaces: String) {
    ASUS("ASUS", "com.asus", "asusims"),
    BLACKVIEW("Blackview", "com.blackview", "com.agui"),
    BOOX("BOOX", "com.onyx"),
    GOOGLE("Google Pixel", "com.google"),
    HONOR("Honor", "com.hihonor"),
    HUAWEI("Huawei", "com.huawei"),
    LENOVO("Lenovo / ZUI", "com.lenovo", "com.zui"),
    LG("LG", "com.lge", "com.lg"),
    LINEAGE("LineageOS", "org.lineageos", "com.cyanogenmod"),
    MEIZU("Meizu / Flyme", "com.meizu", "com.flyme"),
    MOTOROLA("Motorola", "com.motorola"),
    NOKIA("Nokia / HMD", "com.hmdglobal", "com.nokia", "com.evenwell"),
    NOTHING("Nothing / CMF", "com.nothing", "com.nt"),
    NUBIA("Nubia / RedMagic", "cn.nubia", "com.nubia"),
    ONEPLUS("OnePlus", "com.oneplus", "cn.oneplus", "net.oneplus", "com.oplus", "com.coloros", "com.heytap"),
    OPPO("OPPO", "com.oppo", "com.oplus", "com.coloros", "com.heytap", "com.nearme"),
    REALME("realme", "com.realme", "com.oplus", "com.coloros", "com.heytap"),
    SAMSUNG("Samsung", "com.samsung", "com.sec", "com.samsung.android"),
    SHARP("Sharp", "jp.co.sharp"),
    SONY("Sony", "com.sony", "com.sonymobile", "com.sonyericsson"),
    TCL("TCL / Alcatel", "com.tcl", "com.tct", "com.alcatel", "com.jrdcom"),
    TRANSSION("Infinix / TECNO / itel", "com.transsion", "com.infinix", "com.tecno", "com.itel"),
    VIVO("vivo / iQOO", "com.vivo", "com.bbk", "com.iqoo"),
    XIAOMI("Xiaomi / Redmi / POCO", "com.miui", "com.xiaomi", "com.mi", "android.miui", "com.poco", "com.mipay"),
    ZTE("ZTE", "com.zte", "zte.com");

    fun matches(app: AppPackage): Boolean =
        app.category == PackageCategory.OEM && namespaces.any { app.packageName.startsWith("$it.") }
}

internal val debloatPackLevels = listOf(RemovalRisk.RECOMMENDED, RemovalRisk.ADVANCED, RemovalRisk.EXPERT)

internal data class DebloatPack(
    val risk: RemovalRisk = RemovalRisk.RECOMMENDED,
    val brand: PackageBrand? = null,
    val category: PackageCategory? = null
) {
    fun matching(apps: List<AppPackage>): List<AppPackage> {
        if (risk !in debloatPackLevels) return emptyList()
        return apps.filter { app ->
            app.removalRisk == risk && (category == null || app.category == category) &&
                (brand == null || brand.matches(app))
        }
    }
}
