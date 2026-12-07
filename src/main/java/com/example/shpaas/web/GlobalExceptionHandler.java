package com.example.shpaas.web;

import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.ui.Model;

import com.example.shpaas.service.DeploymentException;
import com.example.shpaas.service.DeploymentNotFoundException;
import com.example.shpaas.service.ProcessException;
import com.example.shpaas.service.ValidationException;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ValidationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String validationError(ValidationException exception, Model model) {
        model.addAttribute("error", exception.getMessage());
        return "error";
    }

    @ExceptionHandler(DeploymentNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String notFound(DeploymentNotFoundException exception, Model model) {
        model.addAttribute("error", exception.getMessage());
        return "error";
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String uploadTooLarge(MaxUploadSizeExceededException exception, Model model) {
        model.addAttribute("error", "Uploaded archive is too large");
        return "error";
    }

    @ExceptionHandler({DeploymentException.class, ProcessException.class, IOException.class})
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public String operationError(Exception exception, Model model) {
        model.addAttribute("error", exception.getMessage());
        return "error";
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public String unexpectedError(Exception exception, Model model) {
        model.addAttribute("error", "Unexpected error: " + exception.getMessage());
        return "error";
    }
}
