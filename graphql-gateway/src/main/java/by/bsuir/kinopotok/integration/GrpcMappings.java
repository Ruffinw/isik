package by.bsuir.kinopotok.integration;
import by.bsuir.kinopotok.contracts.model.*;import by.bsuir.kinopotok.grpc.catalog.*;import by.bsuir.kinopotok.grpc.subscription.*;import java.math.BigDecimal;import java.time.*;import java.util.UUID;
final class GrpcMappings{
 private GrpcMappings(){}
 static ContentView content(ContentMessage c){return new ContentView(UUID.fromString(c.getId()),c.getTitle(),c.getType(),blank(c.getDescription()),c.getYear(),c.getDurationMin(),c.getAgeRating(),c.getStatus(),c.getAvgRating(),c.getPopularity(),c.getPublishedAt().isBlank()?null:LocalDateTime.parse(c.getPublishedAt()),c.getCategoriesList().stream().map(x->new CategoryView(UUID.fromString(x.getId()),x.getName(),x.getSlug())).toList(),c.getUpdatedAt().isBlank()?LocalDateTime.now():LocalDateTime.parse(c.getUpdatedAt()));}
 static SubscriptionView subscription(SubscriptionReply s){if(!s.getExists())return null;return new SubscriptionView(UUID.fromString(s.getId()),s.getPlanCode(),new BigDecimal(s.getPrice()),s.getCurrency(),s.getPeriodDays(),s.getMaxQuality(),s.getStatus(),LocalDateTime.parse(s.getStartsAt()),LocalDateTime.parse(s.getEndsAt()),s.getAutoRenew(),s.getPaymentId().isBlank()?null:UUID.fromString(s.getPaymentId()));}
 static EntitlementView entitlement(EntitlementReply e){return new EntitlementView(e.getActive(),blank(e.getMaxQuality()),e.getExpiresAt().isBlank()?null:LocalDateTime.parse(e.getExpiresAt()),e.getSubscriptionId().isBlank()?null:UUID.fromString(e.getSubscriptionId()));}
 static String blank(String value){return value==null||value.isBlank()?null:value;}
}
