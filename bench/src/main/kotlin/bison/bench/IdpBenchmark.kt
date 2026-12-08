package bison.bench

import ec.BISON
import com.nimbusds.openid.connect.sdk.Nonce

internal object IdpBenchmark {
    @JvmStatic
    fun main(args: Array<String>) {
        val iterations = BenchmarkSupport.iterations()
        val warmup = BenchmarkSupport.warmup()
        BenchmarkSupport.runRecord("IdP", iterations, warmup)

        val blind = BISON.GenerateBlind()
        val blindedScopeId = Base64Url.encode(BISON.Blind(Tokens.SCOPE_ID.toByteArray(), blind))
        val requestNonce = Tokens.expectedNonce(Nonce("fixed-service-provider-nonce"))

        repeat(warmup + iterations) { index ->
            val started = System.nanoTime()
            val issued = Tokens.issue(blindedScopeId, requestNonce)
            val duration = System.nanoTime() - started

            val claims = issued.jwtClaimsSet
            require(Base64Url.decode(claims.subject).size == 32)
            require(claims.subject.isNotEmpty())
            require(claims.audience.single() == blindedScopeId)
            require(claims.getStringClaim("pairwise_subject_type") == "bison")
            require(claims.getStringClaim("nonce") == requestNonce)
            require(issued.signature != null)
            BenchmarkSupport.sink = BenchmarkSupport.sink xor
                (issued.signature.toString().hashCode().toLong() + claims.subject.hashCode())

            if (index >= warmup) {
                BenchmarkSupport.sample(index - warmup, "IdP", duration)
            }
        }
        BenchmarkSupport.reportSink()
    }
}
