package tn.hydra.imports;

import java.util.List;

/** A column HYDRA knows. label: the title in the model file; words: the titles that companies use, without accents, the most precise first. */
public record ImportField(String key, String label, List<String> words) {}
