package by.bsuir.kinopotok.recommendation;

import by.bsuir.kinopotok.contracts.model.ContentView;
import by.bsuir.kinopotok.contracts.model.RecommendationItemView;
import by.bsuir.kinopotok.contracts.port.CatalogClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RecommendationService {
    private final RecommendationRepository repository;
    private final CatalogClient catalogClient;

    public RecommendationService(RecommendationRepository repository, CatalogClient catalogClient) {
        this.repository = repository;
        this.catalogClient = catalogClient;
    }

    public List<RecommendationItemView> getRecommendations(UUID userId, int limit) {
        List<RecommendationRepository.Row> rows = repository.findByUser(userId, limit);
        Map<UUID, ContentView> cards = catalogClient.getContentCards(
                        rows.stream().map(RecommendationRepository.Row::contentId).toList())
                .stream().collect(Collectors.toMap(ContentView::id, Function.identity()));
        return rows.stream()
                .map(row -> new RecommendationItemView(cards.get(row.contentId()), row.score(), row.reason()))
                .toList();
    }
}
