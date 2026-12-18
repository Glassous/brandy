package com.glassous.brandy

import org.junit.Assert.assertTrue
import org.junit.Test

class CosUploadTest {
    @Test fun signsCanonicalPutRequest() {
        val authorization = CosUpload.authorization(
            "demo-1250000000.cos.ap-test.myqcloud.com", "disk/user/abc.txt", "temporary-id",
            "temporary-secret", "token/+= test", 1700000000, 1700003600,
        )
        assertTrue(authorization.endsWith("q-signature=0527bfc8d924c1a19f8bc4d00c1eaabb15af8f17"))
        assertTrue(authorization.contains("q-header-list=host;x-cos-security-token"))
        val specialCharacterSignature = CosUpload.authorization(
            "demo-1250000000.cos.ap-test.myqcloud.com", "disk/user/abc.txt", "temporary-id",
            "temporary-secret", "token*", 1700000000, 1700003600,
        )
        assertTrue(specialCharacterSignature.endsWith("q-signature=416ffdd1f7acc712547b3bd8f13c1d8c4ddc4704"))
    }
}
