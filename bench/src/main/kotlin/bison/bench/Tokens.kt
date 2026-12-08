package bison.bench

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSASigner
import com.nimbusds.jose.jwk.Curve
import com.nimbusds.jose.jwk.ECKey
import com.nimbusds.jose.jwk.gen.ECKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import com.nimbusds.oauth2.sdk.id.Issuer
import com.nimbusds.openid.connect.sdk.Nonce
import ec.BISON
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Date
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalEncodingApi::class)
internal object Base64Url {
    fun encode(value: ByteArray): String = Base64.UrlSafe.encode(value).trimEnd('=')
    fun decode(value: String): ByteArray = Base64.UrlSafe.decode(value)
}

// Both JVM role benchmarks use this token issuer.
internal object Tokens {
    const val SCOPE_ID = "grazing.website"
    const val SERVICE_PROVIDER_ORIGIN = "https://bison.grazing.website"
    val ISSUER: Issuer = Issuer("https://choose.from.bison.pics")
    val USER_SECRET = "0ea26b3a-151c-47e3-88a6-b2320af0fc1e".toByteArray()

    // Key generation is setup and is never part of a measured sample.
    val PRIVATE_KEY: ECKey = ECKeyGenerator(Curve.P_256).keyID("ephemeralIDPKeypair").generate()
    val PUBLIC_KEY: ECKey = PRIVATE_KEY.toPublicJWK()

    // Mirrors BISON claims and ES256 signing in identity-provider/src/main/kotlin/bison/Main.kt.
    // Measured by IdpBenchmark and used outside the timer to prepare RpBenchmark inputs.
    fun issue(encodedBlindedScopeId: String, requestNonce: String): SignedJWT {
        val claims = JWTClaimsSet.Builder()
            .issuer(ISSUER.toString())
            .issueTime(Date())
            .expirationTime(Date(Date().time + 60 * 1000))
            .claim("nonce", requestNonce)
            .apply {
                val blindedScopeId = Base64Url.decode(encodedBlindedScopeId)
                val blindedPseudonym = BISON.BlindEvaluate(USER_SECRET, blindedScopeId)
                claim("pairwise_subject_type", "bison")
                subject(Base64Url.encode(blindedPseudonym))
                audience(Base64Url.encode(blindedScopeId))
            }.build()

        val jwt = SignedJWT(
            JWSHeader.Builder(JWSAlgorithm.ES256).keyID(PRIVATE_KEY.keyID).build(),
            claims,
        )
        jwt.sign(ECDSASigner(PRIVATE_KEY))
        return jwt
    }

    // Mirrors the nonce hash in service-provider/src/main/kotlin/bison/Main.kt.
    fun expectedNonce(nonce: Nonce): String = Base64Url.encode(
        MessageDigest.getInstance("SHA-512").digest(
            "BISON:$SERVICE_PROVIDER_ORIGIN:$nonce".toByteArray(StandardCharsets.UTF_8),
        ),
    )
}
