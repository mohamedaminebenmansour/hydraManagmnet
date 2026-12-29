package tn.hydra.project;

import java.util.UUID;
import tn.hydra.user.AppUser;

/** T341: a chantier was just created, in the same transaction. A module that prepares something for it listens. */
public record NewSite(UUID id, AppUser by) {}
