package by.bsuir.kinopotok.contracts.model;

import java.util.List;
import java.util.UUID;
import java.time.LocalDate;

public record UserView(
        UUID id,
        String email,
        String displayName,
        LocalDate birthDate,
        String status,
        List<String> roles,
        String language,
        String preferredQuality,
        String employeePosition,
        String employeeDepartment
) {
    public ClientProfileView clientProfile() {
        return roles.contains("CLIENT") ? new ClientProfileView(language, preferredQuality) : null;
    }

    public EmployeeProfileView employeeProfile() {
        return roles.contains("EMPLOYEE") ? new EmployeeProfileView(employeePosition, employeeDepartment) : null;
    }
}
