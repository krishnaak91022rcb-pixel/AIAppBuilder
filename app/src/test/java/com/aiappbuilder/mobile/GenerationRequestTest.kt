package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.domain.model.CodeLanguage
import com.aiappbuilder.mobile.domain.model.GenerationRequest
import com.aiappbuilder.mobile.domain.model.UiFramework
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GenerationRequestTest {

    @Test
    fun validRequestHasNoError() {
        assertNull(TestData.request().validationError())
    }

    @Test
    fun rejectsShortNameAndDescription() {
        assertNotNull(TestData.request(name = "A").validationError())
        assertNotNull(TestData.request(description = "short").validationError())
        assertNotNull(TestData.request(description = "x".repeat(GenerationRequest.MAX_DESCRIPTION + 1)).validationError())
    }

    @Test
    fun composeRequiresKotlin() {
        assertNotNull(TestData.request(language = CodeLanguage.JAVA, ui = UiFramework.COMPOSE).validationError())
        assertNull(TestData.request(language = CodeLanguage.JAVA, ui = UiFramework.XML_VIEWS).validationError())
    }

    @Test
    fun rejectsUnsupportedMinSdk() {
        assertNotNull(TestData.request(minSdk = 10).validationError())
        assertNotNull(TestData.request(minSdk = 99).validationError())
    }

    @Test
    fun derivesValidPackageNames() {
        assertEquals("com.example.todo", TestData.request(name = "Todo").packageName)
        assertEquals("com.example.mytodoapp", TestData.request(name = "My Todo App!").packageName)
        assertEquals("com.example.app2048", TestData.request(name = "2048").packageName)
        assertEquals("com.example.classapp", TestData.request(name = "Class").packageName)
        assertEquals("com.example.app", TestData.request(name = "!!").packageName)
    }
}
