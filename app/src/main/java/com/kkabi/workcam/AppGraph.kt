package com.kkabi.workcam

import android.content.Context
import com.kkabi.workcam.data.PhotoRepository
import com.kkabi.workcam.data.WorkCamDatabase
import com.kkabi.workcam.ocr.BarcodeReader
import com.kkabi.workcam.ocr.MlKitBarcodeReader
import com.kkabi.workcam.ocr.MlKitProductCodeOcr
import com.kkabi.workcam.ocr.ProductCodeOcr
import com.kkabi.workcam.settings.SettingsStore
import com.kkabi.workcam.storage.GalleryExporter
import com.kkabi.workcam.storage.PhotoStore

/** 수동 DI — 앱 전체에서 하나씩만 쓰는 저장소 묶음. */
class AppGraph private constructor(context: Context) {
    private val appContext = context.applicationContext

    val database: WorkCamDatabase = WorkCamDatabase.build(appContext)
    val photoStore: PhotoStore = PhotoStore(appContext)
    val galleryExporter: GalleryExporter = GalleryExporter(appContext)
    val settingsStore: SettingsStore = SettingsStore(appContext)
    val productCodeOcr: ProductCodeOcr = MlKitProductCodeOcr()
    val barcodeReader: BarcodeReader = MlKitBarcodeReader()
    val repository: PhotoRepository = PhotoRepository(
        dao = database.photoDao(),
        folderDao = database.folderDao(),
        photoStore = photoStore,
        galleryExporter = galleryExporter
    )

    companion object {
        @Volatile
        private var instance: AppGraph? = null

        fun get(context: Context): AppGraph =
            instance ?: synchronized(this) {
                instance ?: AppGraph(context).also { instance = it }
            }
    }
}
