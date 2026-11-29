package com.perol.asdpl.pixivez.feature.user

import com.perol.asdpl.pixivez.data.model.ProfileBean
import com.perol.asdpl.pixivez.data.model.ProfileImageUrls
import com.perol.asdpl.pixivez.data.model.ProfilePublicityBean
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.data.model.UserDetail
import com.perol.asdpl.pixivez.data.model.WorkspaceBean
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserDetailFormattingTest {
    @Test
    fun displaysIndentedJsonWithNestedDetailsAndDefaultFields() {
        val user = User(42, "作家", "artist", ProfileImageUrls(""), "first line\nsecond line")
        user.is_blocked = false
        val detail =
            UserDetail(
                user = user,
                profile =
                    ProfileBean(
                        gender = null,
                        birth = null,
                        birth_day = null,
                        region = null,
                        country_code = null,
                        job = null,
                        background_image_url = null,
                        twitter_account = null,
                        twitter_url = null,
                        pawoo_url = null,
                    ),
                profile_publicity = ProfilePublicityBean("", "", "", "", ""),
                workspace = WorkspaceBean("", "", "", "", "", "", "", "", "", "", "", "", null),
            )

        val text = formatUserDetail(detail)
        val json = Json.parseToJsonElement(text).jsonObject
        val encodedUser = json.getValue("user").jsonObject

        assertTrue(text.startsWith("{\n    \"user\": {\n"))
        assertEquals(42, encodedUser.getValue("id").jsonPrimitive.int)
        assertEquals("作家", encodedUser.getValue("name").jsonPrimitive.content)
        assertEquals(user.comment, encodedUser.getValue("comment").jsonPrimitive.content)
        assertEquals(
            0,
            json
                .getValue("profile")
                .jsonObject
                .getValue("total_illusts")
                .jsonPrimitive.int,
        )
        assertEquals(setOf("user", "profile", "profile_publicity", "workspace"), json.keys)
    }
}
