package com.epicclaim.app.epic

import com.epicclaim.app.data.OfferInfo
import java.net.URLEncoder

object EpicConstants {
    const val EPIC_CLIENT_ID = "875a3b57d3a640a6b7f9b4e883463ab4"

    const val STORE_HOMEPAGE = "https://store.epicgames.com/"
    const val STORE_HOMEPAGE_EN = "${STORE_HOMEPAGE}en-US/"
    const val STORE_CART_EN = "${STORE_HOMEPAGE}en-US/cart"

    const val ID_LOGIN_ENDPOINT = "https://www.epicgames.com/id/login"
    const val GRAPHQL_ENDPOINT = "https://store.epicgames.com/graphql"
    const val STORE_CONTENT = "https://store-content-ipv4.ak.epicgames.com/api/en-US/content"
    const val FREE_GAMES_PROMOTIONS_ENDPOINT =
        "https://store-site-backend-static-ipv4.ak.epicgames.com/freeGamesPromotions"
    const val EPIC_PURCHASE_ENDPOINT = "https://www.epicgames.com/store/purchase"

    const val EULA_AGREEMENTS_ENDPOINT =
        "https://eulatracking-public-service-prod-m.ol.epicgames.com/eulatracking/api/public/agreements"
    val REQUIRED_EULAS = listOf("epicgames_privacy_policy_no_table", "egstore")

    // Persisted GraphQL query hashes matching epicgames-freegames-node
    const val HASH_SEARCH_STORE = "7d58e12d9dd8cb14c84a3ff18d360bf9f0caa96bf218f2c5fda68ba88d68a437"
    const val HASH_PAGE_SLUG_MAPPING = "781fd69ec8116125fa8dc245c0838198cdf5283e31647d08dfa27f45ee8b1f30"
    const val HASH_OFFERS_VALIDATION = "3c9bb0f213f6d0cb6bf056e6b206ba166c8dd59d014618e4d59bff11689f403a"
    const val HASH_CATALOG_OFFER = "abafd6e0aa80535c43676f533f0283c7f5214a59e9fae6ebfb37bed1b1bb2e9b"

    fun buildLoginUrl(redirectUrl: String = STORE_HOMEPAGE_EN): String {
        val encodedRedirect = URLEncoder.encode(redirectUrl, "UTF-8")
        return "$ID_LOGIN_ENDPOINT?noHostRedirect=true&redirectUrl=$encodedRedirect&client_id=$EPIC_CLIENT_ID"
    }

    fun buildPurchaseUrl(offer: OfferInfo): String {
        return "$EPIC_PURCHASE_ENDPOINT?highlightColor=0078f2&offers=1-${offer.offerNamespace}-${offer.offerId}&orderId&purchaseToken&showNavigation=true"
    }

    fun buildBatchCheckoutUrl(offers: List<OfferInfo>): String {
        val offersParams = offers.joinToString("") { "&offers=1-${it.offerNamespace}-${it.offerId}" }
        val checkoutUrl =
            "$EPIC_PURCHASE_ENDPOINT?highlightColor=0078f2$offersParams&orderId&purchaseToken&showNavigation=true"
        return buildLoginUrl(checkoutUrl)
    }
}
