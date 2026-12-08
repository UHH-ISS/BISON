package bison.bench

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jwt.SignedJWT
import com.nimbusds.oauth2.sdk.id.ClientID
import com.nimbusds.openid.connect.sdk.Nonce
import com.nimbusds.openid.connect.sdk.validators.IDTokenValidator
import ec.BISON
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Date

private const val TOKEN_BLOCK_SIZE = 100

private data class RpFixture(
    val blind: ByteArray,
    val token: SignedJWT,
    val originalNonce: Nonce,
    val expectedNonce: String,
)

internal object RpBenchmark {
    @JvmStatic
    fun main(args: Array<String>) {
        val iterations = BenchmarkSupport.iterations()
        val warmup = BenchmarkSupport.warmup()
        BenchmarkSupport.runRecord("RP", iterations, warmup)

        val localJwkSet = JWKSet(Tokens.PUBLIC_KEY)
        var fixtures = emptyList<RpFixture>()
        var fixtureIndex = TOKEN_BLOCK_SIZE
        var expectedIdentifier: String? = null

        repeat(warmup + iterations) { index ->
            if (fixtureIndex >= fixtures.size) {
                // IdP work and all key/nonce/blind generation stay outside RP samples.
                // A block is small enough that each 60-second token remains fresh.
                fixtures = List(TOKEN_BLOCK_SIZE) { createFixture() }
                fixtureIndex = 0
            }
            val fixture = fixtures[fixtureIndex++]
            val expiration = fixture.token.jwtClaimsSet.expirationTime
            require(expiration != null && expiration.after(Date())) { "RP token expired before measurement" }

            // RP: mirror client ID calculation, token validation, and finalization in
            // service-provider/src/main/kotlin/bison/Main.kt using a local JWK set.
            val started = System.nanoTime()
            val expectedClientIDForClaimedBlind = ClientID(
                Base64Url.encode(BISON.Blind(Tokens.SCOPE_ID.toByteArray(), fixture.blind)),
            )
            val validator = IDTokenValidator(
                Tokens.ISSUER,
                expectedClientIDForClaimedBlind,
                JWSAlgorithm.ES256,
                localJwkSet,
            )
            val expectedNonce = Base64Url.encode(
                MessageDigest.getInstance("SHA-512").digest(
                    "BISON:${Tokens.SERVICE_PROVIDER_ORIGIN}:${fixture.originalNonce}"
                        .toByteArray(StandardCharsets.UTF_8),
                ),
            )
            val claims = validator.validate(fixture.token, Nonce(expectedNonce))
            require(claims.getStringClaim("pairwise_subject_type") == "bison")
            val userIdentifier = Base64Url.encode(
                BISON.Finalize(
                    Tokens.SCOPE_ID.toByteArray(),
                    fixture.blind,
                    Base64Url.decode(claims.subject.value),
                ),
            )
            val duration = System.nanoTime() - started

            require(expiration.after(Date())) { "RP token expired during measurement" }
            require(fixture.expectedNonce == expectedNonce)
            val reference = expectedIdentifier ?: userIdentifier.also { expectedIdentifier = it }
            require(userIdentifier == reference) { "Pairwise identifier changed between fresh tokens" }
            BenchmarkSupport.sink = BenchmarkSupport.sink xor
                (userIdentifier.hashCode().toLong() + claims.subject.value.hashCode())

            if (index >= warmup) {
                BenchmarkSupport.sample(index - warmup, "RP", duration)
            }
        }
        BenchmarkSupport.reportSink()
    }

    private fun createFixture(): RpFixture {
        val originalNonce = Nonce()
        val expectedNonce = Tokens.expectedNonce(originalNonce)
        val blind = BISON.GenerateBlind()
        val blindedScopeId = Base64Url.encode(BISON.Blind(Tokens.SCOPE_ID.toByteArray(), blind))
        val issued = Tokens.issue(blindedScopeId, expectedNonce)
        val claims = issued.jwtClaimsSet
        val expiration = claims.expirationTime
        require(expiration.time >= claims.issueTime.time + 60_000 && expiration.after(Date()))
        return RpFixture(blind, issued, originalNonce, expectedNonce)
    }
}
