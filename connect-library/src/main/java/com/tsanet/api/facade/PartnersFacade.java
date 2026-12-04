package com.tsanet.api.facade;

import com.tsanet.api.connectapi.dto.PartnerSelectionDto;
import java.util.List;

public interface PartnersFacade {
    List<PartnerSelectionDto> searchPartners(String searchTerm);

    /**
     * Semantic partner search through {@code GET /v1/partners/search}.
     *
     * @deprecated The Connect API has deprecated this endpoint, with a sunset of 2027-07-31,
     *     and it has never returned results on BETA or DEV. Where the API's deprecation is
     *     deployed the call fails with 410 Gone, and on BETA and DEV before that with 500;
     *     either way it throws {@link com.tsanet.api.ConnectApiException}.
     *     Use {@link #searchPartners(String)}.
     *     This method will be removed from the SDK when the API removes the endpoint.
     */
    @Deprecated(forRemoval = true)
    List<PartnerSelectionDto> searchPartnersSemantic(String query, Integer limit);

    List<PartnerSelectionDto> listStoredPartners();

    List<PartnerSelectionDto> listStoredPartnersForSearchTerm(String searchTerm);
}
