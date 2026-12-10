package com.cineswift.theatre.api.exception;

import com.cineswift.common.exception.ResourceNotFoundException;

public class SectionNotFoundException extends ResourceNotFoundException {

    public SectionNotFoundException(Long sectionId) {
        super(String.format("Section not found with id: %d", sectionId));
    }

    public SectionNotFoundException(String message) {
        super(message);
    }
}
