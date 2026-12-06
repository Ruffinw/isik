package by.bsuir.kinopotok.contracts.port;

import by.bsuir.kinopotok.contracts.model.RecommendationItemView;
import java.util.List;
import java.util.UUID;

public interface RecommendationClient { List<RecommendationItemView> getRecommendations(UUID userId, int limit); }
