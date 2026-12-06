package by.bsuir.kinopotok.identity;

import by.bsuir.kinopotok.contracts.NotFoundException;
import by.bsuir.kinopotok.contracts.model.UserView;
import by.bsuir.kinopotok.grpc.identity.*;
import by.bsuir.kinopotok.runtime.AuthorizationSupport;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.util.UUID;

@Service
public class IdentityGrpcService extends IdentityApiGrpc.IdentityApiImplBase {
    private final IdentityService service;
    public IdentityGrpcService(IdentityService service) { this.service = service; }

    @Override public void getUser(UserRequest request, StreamObserver<UserMessage> observer) {
        execute(observer, () -> { UUID id=UUID.fromString(request.getUserId()); AuthorizationSupport.requireSubjectOrAdmin(id); return map(service.getUser(id)); });
    }
    @Override public void createUser(CreateUserRequest request, StreamObserver<UserMessage> observer) {
        execute(observer, () -> { AuthorizationSupport.requireAnyRole("SERVICE"); return map(service.createUser(
                UUID.fromString(request.getUserId()), request.getEmail(), request.getDisplayName(),
                request.getBirthDate().isBlank()?null:LocalDate.parse(request.getBirthDate()), request.getRolesList(),
                UUID.fromString(request.getRequestId()))); });
    }
    @Override public void listNotificationRecipients(RecipientsRequest request, StreamObserver<UserListReply> observer) {
        execute(observer, () -> { AuthorizationSupport.requireAnyRole("SERVICE"); return UserListReply.newBuilder()
                .addAllItems(service.recipients(request.getRole()).stream().map(this::map).toList()).build(); });
    }
    @Override public void assignRole(AssignRoleRequest request, StreamObserver<UserMessage> observer) {
        execute(observer, () -> { AuthorizationSupport.requireAnyRole("ADMIN"); return map(service.assignRole(
                UUID.fromString(request.getUserId()), request.getRole(), request.getEnabled(), UUID.fromString(request.getRequestId()))); });
    }
    @Override public void changeStatus(ChangeStatusRequest request, StreamObserver<UserMessage> observer) {
        execute(observer, () -> { AuthorizationSupport.requireAnyRole("ADMIN"); return map(service.changeStatus(
                UUID.fromString(request.getUserId()), request.getStatus(), UUID.fromString(request.getRequestId()))); });
    }
    @Override public void listUsers(ListUsersRequest request, StreamObserver<UserListReply> observer) {
        execute(observer, () -> { AuthorizationSupport.requireAnyRole("ADMIN"); return UserListReply.newBuilder()
                .addAllItems(service.list(request.getSearch(), request.getStatus(), request.getRole(),
                        request.getLimit(), request.getOffset()).stream().map(this::map).toList()).build(); });
    }
    @Override public void updateEmployeeProfile(UpdateEmployeeProfileRequest request, StreamObserver<UserMessage> observer) {
        execute(observer, () -> { AuthorizationSupport.requireAnyRole("ADMIN"); return map(service.updateEmployeeProfile(
                UUID.fromString(request.getUserId()), request.getPosition(), request.getDepartment(),
                UUID.fromString(request.getRequestId()))); });
    }
    private UserMessage map(UserView user) { return UserMessage.newBuilder().setId(user.id().toString()).setEmail(user.email())
            .setDisplayName(user.displayName()).setBirthDate(user.birthDate()==null?"":user.birthDate().toString())
            .setStatus(user.status()).addAllRoles(user.roles()).setLanguage(user.language()==null?"":user.language())
            .setPreferredQuality(user.preferredQuality()==null?"":user.preferredQuality())
            .setEmployeePosition(user.employeePosition()==null?"":user.employeePosition())
            .setEmployeeDepartment(user.employeeDepartment()==null?"":user.employeeDepartment()).build(); }
    private <T> void execute(StreamObserver<T> observer, Operation<T> operation) { try { observer.onNext(operation.run()); observer.onCompleted(); }
        catch (NotFoundException e) { observer.onError(Status.NOT_FOUND.withDescription(e.getMessage()).asRuntimeException()); }
        catch (io.grpc.StatusRuntimeException e) { observer.onError(e); }
        catch (RuntimeException e) { observer.onError(Status.INVALID_ARGUMENT.withDescription(e.getMessage()).asRuntimeException()); } }
    private interface Operation<T> { T run(); }
}
