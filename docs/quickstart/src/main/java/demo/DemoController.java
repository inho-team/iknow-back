package demo;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import run.iknow.back.web.ApiException;

@RestController
public class DemoController {
    @GetMapping("/sample-note")
    public String note() {
        throw new ApiException(404, "NOTE_NOT_FOUND", "Note not found.");
    }
}
