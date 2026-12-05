package com.pixiv.api.network

import com.pixiv.api.model.*
import retrofit2.http.*

/**
 * Pixiv 网页 API（www.pixiv.net ajax）。鉴权靠 Cookie（PHPSESSID / cf_clearance 等），
 * 写操作（block/save）需要 `x-csrf-token` 头。
 */
interface PixivWebApi {

    @GET("ajax/illust/{illust_id}")
    suspend fun getWebIllust(@Path("illust_id") illustId: Long): WebResponse<WebIllust>

    @GET("ajax/novel/{novel_id}")
    suspend fun getNovelWeb(@Path("novel_id") novelId: Long): WebResponse<WebNovel>

    /** 每 P 真实原图宽高（app-api 不提供，用于多 P 详情预置展示高度）。 */
    @GET("ajax/illust/{illust_id}/pages")
    suspend fun getIllustPages(@Path("illust_id") illustId: Long): WebResponse<List<WebIllustPage>>

    @GET("ajax/user/{user_id}")
    suspend fun getWebUserDetail(
        @Path("user_id") userId: Long,
        @Query("full") full: Int = 1,
        @Query("lang") lang: String = "zh",
    ): WebResponse<WebUserDetail>

    @POST("ajax/block/save")
    suspend fun saveBlock(
        @Header("x-csrf-token") csrfToken: String,
        @Body request: BlockSaveRequest,
    ): WebResponse<Any>
}
