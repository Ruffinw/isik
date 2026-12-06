package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.model.ViewingView;
import by.bsuir.kinopotok.contracts.model.WatchAccessView;
import by.bsuir.kinopotok.contracts.port.PlaybackClient;
import by.bsuir.kinopotok.grpc.playback.HistoryRequest;
import by.bsuir.kinopotok.grpc.playback.PlaybackApiGrpc;
import by.bsuir.kinopotok.grpc.playback.RecordProgressRequest;
import by.bsuir.kinopotok.grpc.playback.StartWatchingRequest;
import by.bsuir.kinopotok.grpc.playback.UpdateProgressRequest;
import by.bsuir.kinopotok.grpc.playback.ViewingReply;
import by.bsuir.kinopotok.grpc.playback.WatchAccessReply;
import by.bsuir.kinopotok.grpc.playback.WatchAccessRequest;
import by.bsuir.kinopotok.runtime.GrpcChannelFactory;
import io.grpc.StatusRuntimeException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Component
public class GrpcPlaybackClient implements PlaybackClient {
    private final PlaybackApiGrpc.PlaybackApiBlockingStub stub;
    private final GrpcCallExecutor calls;

    public GrpcPlaybackClient(GrpcChannelFactory factory, GrpcCallExecutor calls,
                              @Value("${kinopotok.services.playback.host}") String host,
                              @Value("${kinopotok.services.playback.port}") int port) {
        this.stub = PlaybackApiGrpc.newBlockingStub(factory.create(host, port));
        this.calls = calls;
    }

    @Override public List<ViewingView> getHistory(UUID userId, int limit) {
        return call("Playback/History", () -> calls.read("Playback/History", () -> timed().getHistory(
                HistoryRequest.newBuilder().setUserId(userId.toString()).setLimit(limit).build())))
                .getItemsList().stream().map(this::map).toList();
    }

    @Override public WatchAccessView checkWatchAccess(UUID userId, UUID contentId) {
        WatchAccessReply reply = call("Playback/Access", () -> calls.read("Playback/Access", () -> timed().checkWatchAccess(
                WatchAccessRequest.newBuilder().setUserId(userId.toString()).setContentId(contentId.toString()).build())));
        return new WatchAccessView(reply.getAllowed(), reply.getReason(), GrpcMappings.content(reply.getContent()),
                GrpcMappings.entitlement(reply.getEntitlement()));
    }

    @Override public ViewingView startWatching(UUID userId, UUID contentId, String device, UUID requestId) {
        return map(call("Playback/Start", () -> calls.idempotentMutation("Playback/Start", requestId,
                () -> timed().startWatching(StartWatchingRequest.newBuilder().setUserId(userId.toString())
                        .setContentId(contentId.toString()).setDevice(device == null ? "" : device)
                        .setRequestId(requestId.toString()).build()))));
    }

    @Override public ViewingView updateProgress(UUID userId, UUID viewingId, int progressSec, UUID requestId) {
        return map(call("Playback/Update", () -> calls.idempotentMutation("Playback/Update", requestId,
                () -> timed().updateProgress(UpdateProgressRequest.newBuilder().setUserId(userId.toString())
                        .setViewingId(viewingId.toString()).setProgressSec(progressSec)
                        .setRequestId(requestId.toString()).build()))));
    }

    @Override public ViewingView recordProgress(UUID userId, UUID contentId, int progressSec, String device, UUID requestId) {
        return map(call("Playback/Progress", () -> calls.idempotentMutation("Playback/Progress", requestId,
                () -> timed().recordProgress(RecordProgressRequest.newBuilder().setUserId(userId.toString())
                        .setContentId(contentId.toString()).setProgressSec(progressSec)
                        .setDevice(device == null ? "" : device).setRequestId(requestId.toString()).build()))));
    }

    private ViewingView map(ViewingReply viewing) {
        return new ViewingView(UUID.fromString(viewing.getId()), GrpcMappings.content(viewing.getContent()),
                viewing.getProgressSec(), viewing.getCompleted(), viewing.getDevice(), LocalDateTime.parse(viewing.getStartedAt()));
    }

    private PlaybackApiGrpc.PlaybackApiBlockingStub timed() {
        return stub.withDeadlineAfter(calls.timeoutMillis(), TimeUnit.MILLISECONDS);
    }

    private <T> T call(String operation, Supplier<T> action) {
        try { return action.get(); } catch (StatusRuntimeException exception) { throw GrpcErrors.map(operation, exception); }
    }
}
