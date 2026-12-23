package com.lynra.kafkatower.ownership.domain;

import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

/**
 * What a repository of append-only data may do: insert and read. It deliberately has no update or
 * delete operation, so no service can add one by accident.
 */
@NoRepositoryBean
public interface AppendOnlyRepository<T, ID> extends Repository<T, ID> {

    T save(T entity);

    Optional<T> findById(ID id);

    List<T> findAllById(Iterable<ID> ids);
}
