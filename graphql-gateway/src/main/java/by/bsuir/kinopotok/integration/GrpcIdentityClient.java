package by.bsuir.kinopotok.integration;

import by.bsuir.kinopotok.contracts.model.UserView;
import by.bsuir.kinopotok.contracts.port.IdentityClient;
import by.bsuir.kinopotok.grpc.identity.AssignRoleRequest;
import by.bsuir.kinopotok.grpc.identity.ChangeStatusRequest;
import by.bsuir.kinopotok.grpc.identity.CreateUserRequest;
import by.bsuir.kinopotok.grpc.identity.IdentityApiGrpc;
import by.bsuir.kinopotok.grpc.identity.ListUsersRequest;
import by.bsuir.kinopotok.grpc.identity.RecipientsRequest;
import by.bsuir.kinopotok.grpc.identity.UpdateEmployeeProfileRequest;
import by.bsuir.kinopotok.grpc.identity.UserMessage;
import by.bsuir.kinopotok.grpc.identity.UserRequest;
import by.bsuir.kinopotok.runtime.GrpcChannelFactory;
import io.grpc.StatusRuntimeException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Component
public class GrpcIdentityClient implements IdentityClient {
    private final IdentityApiGrpc.IdentityApiBlockingStub stub;
    private final GrpcCallExecutor calls;

    public GrpcIdentityClient(GrpcChannelFactory factory, GrpcCallExecutor calls,
                              @Value("${kinopotok.services.identity.host}") String host,
                              @Value("${kinopotok.services.identity.port}") int port) {
        this.stub = IdentityApiGrpc.newBlockingStub(factory.create(host, port));
        this.calls = calls;
    }

    @Override public UserView getUser(UUID id) {
        return map(call("Identity/GetUser", () -> calls.read("Identity/GetUser",
                () -> timed().getUser(UserRequest.newBuilder().setUserId(id.toString()).build()))));
    }

    @Override public UserView createUser(UUID id, String email, String name, LocalDate birthDate,
                                         List<String> roles, UUID requestId) {
        return map(call("Identity/Create", () -> calls.idempotentMutation("Identity/Create", requestId,
                () -> timed().createUser(CreateUserRequest.newBuilder().setUserId(id.toString()).setEmail(email)
                        .setDisplayName(name).setBirthDate(birthDate == null ? "" : birthDate.toString())
                        .addAllRoles(roles).setRequestId(requestId.toString()).build()))));
    }

    @Override public List<UserView> listNotificationRecipients(String role) {
        return call("Identity/Recipients", () -> calls.read("Identity/Recipients",
                () -> timed().listNotificationRecipients(RecipientsRequest.newBuilder().setRole(role).build())))
                .getItemsList().stream().map(this::map).toList();
    }

    @Override public List<UserView> listUsers(String search, String status, String role, int limit, int offset) {
        return call("Identity/ListUsers", () -> calls.read("Identity/ListUsers", () -> timed().listUsers(
                ListUsersRequest.newBuilder().setSearch(value(search)).setStatus(value(status)).setRole(value(role))
                        .setLimit(limit).setOffset(offset).build()))).getItemsList().stream().map(this::map).toList();
    }

    @Override public UserView assignRole(UUID id, String role, boolean enabled, UUID requestId) {
        return map(call("Identity/AssignRole", () -> calls.idempotentMutation("Identity/AssignRole", requestId,
                () -> timed().assignRole(AssignRoleRequest.newBuilder().setUserId(id.toString()).setRole(role)
                        .setEnabled(enabled).setRequestId(requestId.toString()).build()))));
    }

    @Override public UserView changeStatus(UUID id, String status, UUID requestId) {
        return map(call("Identity/Status", () -> calls.idempotentMutation("Identity/Status", requestId,
                () -> timed().changeStatus(ChangeStatusRequest.newBuilder().setUserId(id.toString()).setStatus(status)
                        .setRequestId(requestId.toString()).build()))));
    }

    @Override public UserView updateEmployeeProfile(UUID id, String position, String department, UUID requestId) {
        return map(call("Identity/EmployeeProfile", () -> calls.idempotentMutation("Identity/EmployeeProfile", requestId,
                () -> timed().updateEmployeeProfile(UpdateEmployeeProfileRequest.newBuilder().setUserId(id.toString())
                        .setPosition(position).setDepartment(department).setRequestId(requestId.toString()).build()))));
    }

    private UserView map(UserMessage user) {
        return new UserView(UUID.fromString(user.getId()), user.getEmail(), user.getDisplayName(),
                user.getBirthDate().isBlank() ? null : LocalDate.parse(user.getBirthDate()), user.getStatus(),
                user.getRolesList(), user.getLanguage(), user.getPreferredQuality(),
                user.getEmployeePosition(), user.getEmployeeDepartment());
    }

    private IdentityApiGrpc.IdentityApiBlockingStub timed() {
        return stub.withDeadlineAfter(calls.timeoutMillis(), TimeUnit.MILLISECONDS);
    }

    private <T> T call(String operation, Supplier<T> action) {
        try { return action.get(); } catch (StatusRuntimeException exception) { throw GrpcErrors.map(operation, exception); }
    }

    private String value(String value) { return value == null ? "" : value; }
}
