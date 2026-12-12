package br.com.bugdetective.investigation.infrastructure.persistence;

import br.com.bugdetective.investigation.domain.model.Investigation;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface InvestigationMapper {
    InvestigationJpaEntity toEntity(Investigation model);
    Investigation toDomain(InvestigationJpaEntity entity);
}
