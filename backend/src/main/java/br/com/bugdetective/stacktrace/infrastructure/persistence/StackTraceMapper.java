package br.com.bugdetective.stacktrace.infrastructure.persistence;

import br.com.bugdetective.stacktrace.domain.model.StackTrace;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface StackTraceMapper {
    StackTraceJpaEntity toEntity(StackTrace trace);
    StackTrace toDomain(StackTraceJpaEntity entity);
}
