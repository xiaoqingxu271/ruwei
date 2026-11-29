package com.lc.aiphotoediting.common;

import com.lc.aiphotoediting.agent.CannotCancelTurnException;
import com.lc.aiphotoediting.agent.CannotConfirmTurnException;
import com.lc.aiphotoediting.agent.CannotRetryTurnException;
import com.lc.aiphotoediting.agent.TurnNotFoundException;
import com.lc.aiphotoediting.agent.tool.UnknownToolException;
import com.lc.aiphotoediting.asset.AssetNotFoundException;
import com.lc.aiphotoediting.asset.FileTooLargeException;
import com.lc.aiphotoediting.asset.ImageRejectedException;
import com.lc.aiphotoediting.auth.InvalidCredentialsException;
import com.lc.aiphotoediting.auth.UsernameTakenException;
import com.lc.aiphotoediting.canvas.CanvasToolException;
import com.lc.aiphotoediting.common.TooManyRequestsException;
import com.lc.aiphotoediting.pixels.ImageBusyException;
import com.lc.aiphotoediting.queue.QueueException;
import com.lc.aiphotoediting.run.RunNotFoundException;
import com.lc.aiphotoediting.session.CannotRedoException;
import com.lc.aiphotoediting.session.CannotUndoException;
import com.lc.aiphotoediting.session.EmptySelectionException;
import com.lc.aiphotoediting.session.ExportRejectedException;
import com.lc.aiphotoediting.session.SelectionUnavailableException;
import com.lc.aiphotoediting.session.SessionConflictException;
import com.lc.aiphotoediting.session.SessionNotFoundException;
import com.lc.aiphotoediting.session.StaleSelectionException;
import com.lc.aiphotoediting.storage.StorageException;
import com.lc.aiphotoediting.tool.ToolParamException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(UsernameTakenException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse usernameTaken(UsernameTakenException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(TooManyRequestsException.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    public ErrorResponse tooManyRequests(TooManyRequestsException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ErrorResponse invalidCredentials(InvalidCredentialsException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public ErrorResponse invalidArgument(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .orElse("请求参数不合法");
        return new ErrorResponse(message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse unreadableBody() {
        return new ErrorResponse("请求格式不正确");
    }

    /**
     * 路径/查询参数类型不匹配（例如 UUID 写错）属于客户端错误，不应落到 500。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse badParameterType() {
        return new ErrorResponse("请求参数格式不正确");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse notFound() {
        return new ErrorResponse("接口不存在");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    @ResponseStatus(HttpStatus.METHOD_NOT_ALLOWED)
    public ErrorResponse methodNotAllowed() {
        return new ErrorResponse("请求方法不支持");
    }

    @ExceptionHandler(ImageRejectedException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public ErrorResponse imageRejected(ImageRejectedException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(FileTooLargeException.class)
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    public ErrorResponse fileTooLarge(FileTooLargeException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    public ErrorResponse maxUploadSizeExceeded() {
        return new ErrorResponse("文件超过 20 MB 上限");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorResponse missingFile() {
        return new ErrorResponse("请选择要上传的文件");
    }

    @ExceptionHandler(AssetNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse assetNotFound(AssetNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(RunNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse runNotFound(RunNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(SessionNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse sessionNotFound(SessionNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(UnknownToolException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse unknownTool(UnknownToolException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(CanvasToolException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public ErrorResponse canvasToolRejected(CanvasToolException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(ToolParamException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public ErrorResponse toolParamRejected(ToolParamException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(CannotUndoException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse cannotUndo(CannotUndoException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(ExportRejectedException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public ErrorResponse exportRejected(ExportRejectedException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(CannotRedoException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse cannotRedo(CannotRedoException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(StaleSelectionException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse staleSelection(StaleSelectionException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(SessionConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse sessionConflict(SessionConflictException exception) {
        log.warn("会话写入冲突", exception);
        return new ErrorResponse(exception.getMessage());
    }

    /**
     * 并发确认/重试、异步续跑等写同一行时由乐观锁拒绝；调用方刷新后即可看到最新状态。
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse optimisticConflict(OptimisticLockingFailureException exception) {
        log.warn("并发写冲突", exception);
        return new ErrorResponse("操作冲突，请刷新后重试");
    }

    @ExceptionHandler(EmptySelectionException.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public ErrorResponse emptySelection(EmptySelectionException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(SelectionUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public ErrorResponse selectionUnavailable(SelectionUnavailableException exception) {
        log.error("选区服务不可用", exception);
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(TurnNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorResponse turnNotFound(TurnNotFoundException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(CannotConfirmTurnException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse cannotConfirm(CannotConfirmTurnException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(CannotCancelTurnException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse cannotCancel(CannotCancelTurnException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(CannotRetryTurnException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse cannotRetry(CannotRetryTurnException exception) {
        return new ErrorResponse(exception.getMessage());
    }

    /**
     * SSE 客户端主动断开时 Servlet 容器会抛这个异常，连接已不可写，按调试级别记录即可，
     * 不应作为 500 打进错误日志。
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void clientDisconnected(AsyncRequestNotUsableException exception) {
        log.debug("客户端已断开 SSE 连接", exception);
    }

    @ExceptionHandler(ImageBusyException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public ErrorResponse imageBusy(ImageBusyException exception) {
        log.warn("图片处理配额已满，拒绝请求");
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(StorageException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public ErrorResponse storageUnavailable(StorageException exception) {
        log.error("对象存储操作失败", exception);
        return new ErrorResponse("对象存储不可用，请稍后重试");
    }

    @ExceptionHandler(QueueException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public ErrorResponse queueUnavailable(QueueException exception) {
        log.error("任务队列不可用", exception);
        return new ErrorResponse(exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ErrorResponse unexpected(Exception exception) {
        log.error("未处理的异常", exception);
        return new ErrorResponse("服务器内部错误");
    }
}
