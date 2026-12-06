package by.bsuir.kinopotok.auth;

import by.bsuir.kinopotok.contracts.model.UserView;
import by.bsuir.kinopotok.grpc.identity.CreateUserRequest;
import by.bsuir.kinopotok.grpc.identity.IdentityApiGrpc;
import by.bsuir.kinopotok.grpc.identity.UserMessage;
import by.bsuir.kinopotok.grpc.identity.UserRequest;
import by.bsuir.kinopotok.runtime.GrpcChannelFactory;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
class IdentityAuthClient {
    private final IdentityApiGrpc.IdentityApiBlockingStub stub;

    IdentityAuthClient(GrpcChannelFactory factory,
                       @Value("${kinopotok.services.identity.host}") String host,
                       @Value("${kinopotok.services.identity.port}") int port) {
        stub = IdentityApiGrpc.newBlockingStub(factory.create(host, port));
    }

    UserView create(UUID id, String email, String name, LocalDate birth, List<String> roles, UUID requestId) {
        return map(stub.withDeadlineAfter(2, TimeUnit.SECONDS).createUser(CreateUserRequest.newBuilder()
                .setUserId(id.toString()).setEmail(email).setDisplayName(name)
                .setBirthDate(birth == null ? "" : birth.toString()).addAllRoles(roles)
                .setRequestId(requestId.toString()).build()));
    }

    UserView get(UUID id) {
        return map(stub.withDeadlineAfter(2, TimeUnit.SECONDS)
                .getUser(UserRequest.newBuilder().setUserId(id.toString()).build()));
    }

    Optional<UserView> find(UUID id) {
        try {
            return Optional.of(get(id));
        } catch (StatusRuntimeException exception) {
            if (exception.getStatus().getCode() == Status.Code.NOT_FOUND) return Optional.empty();
            throw exception;
        }
    }

    private UserView map(UserMessage user) {
        return new UserView(UUID.fromString(user.getId()), user.getEmail(), user.getDisplayName(),
                user.getBirthDate().isBlank() ? null : LocalDate.parse(user.getBirthDate()), user.getStatus(),
                user.getRolesList(), user.getLanguage(), user.getPreferredQuality(),
                user.getEmployeePosition(), user.getEmployeeDepartment());
    }
}
