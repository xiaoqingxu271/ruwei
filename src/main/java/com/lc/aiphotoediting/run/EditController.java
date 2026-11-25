package com.lc.aiphotoediting.run;

import com.lc.aiphotoediting.auth.User;
import com.lc.aiphotoediting.run.dto.EditIn;
import com.lc.aiphotoediting.run.dto.RunOut;
import com.lc.aiphotoediting.run.dto.UpscaleIn;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class EditController {

    private final EditService edits;
    private final RunOutputService outputs;

    public EditController(EditService edits, RunOutputService outputs) {
        this.edits = edits;
        this.outputs = outputs;
    }

    @PostMapping("/edits")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RunOut edit(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody EditIn input
    ) {
        return outputs.output(edits.submitEdit(user.getId(), input));
    }

    @PostMapping("/upscales")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RunOut upscale(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody UpscaleIn input
    ) {
        return outputs.output(edits.submitUpscale(user.getId(), input));
    }
}
