import React from 'react';
import TheatreModal from './TheatreModal';

export default function OnboardVenueModal({ isOpen, onClose, onAddVenue, showToast }) {
  return (
    <TheatreModal
      isOpen={isOpen}
      mode="create"
      onClose={onClose}
      onSubmit={onAddVenue}
      showToast={showToast}
    />
  );
}
